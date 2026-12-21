package com.cowfunk.guitar.midi

import android.content.Context
import android.media.midi.MidiDevice
import android.media.midi.MidiDeviceInfo
import android.media.midi.MidiManager
import android.media.midi.MidiOutputPort
import android.media.midi.MidiReceiver
import android.os.Handler
import android.os.Looper
import com.cowfunk.guitar.model.FunkChord
import com.cowfunk.guitar.model.FunkChordMapper

/**
 * Listens to connected USB/Bluetooth MIDI controllers via Android MidiManager.
 * - Notes C2..D2 (MIDI 36..38): Keyswitch groove presets 0..2
 * - Note D#2 (MIDI 39): Trigger muted down-chuck
 * - Note E2 (MIDI 40): Choke / mute all strings
 * - Notes >= F2 (MIDI 41+): Map single note or held chord to a tight top-4-string funk voicing
 */
class MidiInputHandler(
    private val context: Context,
    private val onChordSelected: (FunkChord) -> Unit,
    private val onGrooveKeyswitch: (Int) -> Unit,
    private val onManualChuck: (Float) -> Unit,
    private val onChokeAll: () -> Unit,
    private val onDeviceCountChanged: (Int) -> Unit
) {
    private val midiManager = context.getSystemService(Context.MIDI_SERVICE) as? MidiManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val openDevices = mutableMapOf<Int, MidiDevice>()
    private val openPorts = mutableListOf<MidiOutputPort>()
    private val heldChordNotes = mutableSetOf<Int>()
    private var running = false

    private val receiver = object : MidiReceiver() {
        override fun onSend(msg: ByteArray, offset: Int, count: Int, timestamp: Long) {
            var i = offset
            val end = offset + count
            while (i < end) {
                val status = msg[i].toInt() and 0xFF
                val cmd = status and 0xF0
                if (cmd == 0x90 || cmd == 0x80) {
                    if (i + 2 >= end) break
                    val note = msg[i + 1].toInt() and 0x7F
                    val velocity = msg[i + 2].toInt() and 0x7F
                    val isNoteOn = (cmd == 0x90 && velocity > 0)
                    handleNote(note, velocity, isNoteOn)
                    i += 3
                } else if (cmd == 0xB0 || cmd == 0xA0 || cmd == 0xE0) {
                    i += 3
                } else if (cmd == 0xC0 || cmd == 0xD0) {
                    i += 2
                } else {
                    i += 1
                }
            }
        }
    }

    private fun handleNote(note: Int, velocity: Int, isNoteOn: Boolean) {
        if (note in 36..40) {
            if (!isNoteOn) return
            when (note) {
                36 -> mainHandler.post { onGrooveKeyswitch(0) }
                37 -> mainHandler.post { onGrooveKeyswitch(1) }
                38 -> mainHandler.post { onGrooveKeyswitch(2) }
                39 -> {
                    val vel = (velocity / 127f).coerceIn(0.3f, 1f)
                    mainHandler.post { onManualChuck(vel) }
                }
                40 -> mainHandler.post { onChokeAll() }
            }
            return
        }

        if (note >= 41) {
            val chord = synchronized(heldChordNotes) {
                if (isNoteOn) {
                    heldChordNotes.add(note)
                    FunkChordMapper.fromMidiNotes(heldChordNotes)
                } else {
                    heldChordNotes.remove(note)
                    null
                }
            }
            if (chord != null) {
                mainHandler.post { onChordSelected(chord) }
            }
        }
    }

    private val deviceCallback = object : MidiManager.DeviceCallback() {
        override fun onDeviceAdded(device: MidiDeviceInfo) {
            openDeviceIfOutput(device)
        }

        override fun onDeviceRemoved(device: MidiDeviceInfo) {
            openDevices.remove(device.id)?.close()
            notifyCount()
        }
    }

    fun start() {
        if (running || midiManager == null) return
        running = true
        midiManager.registerDeviceCallback(deviceCallback, mainHandler)
        @Suppress("DEPRECATION")
        midiManager.devices.forEach { openDeviceIfOutput(it) }
    }

    fun stop() {
        if (!running) return
        running = false
        midiManager?.unregisterDeviceCallback(deviceCallback)
        openPorts.forEach { runCatching { it.disconnect(receiver); it.close() } }
        openPorts.clear()
        openDevices.values.forEach { runCatching { it.close() } }
        openDevices.clear()
        synchronized(heldChordNotes) { heldChordNotes.clear() }
        notifyCount()
    }

    private fun openDeviceIfOutput(info: MidiDeviceInfo) {
        if (info.outputPortCount <= 0 || openDevices.containsKey(info.id)) return
        midiManager?.openDevice(info, { device ->
            if (device == null || !running) {
                device?.close()
                return@openDevice
            }
            openDevices[info.id] = device
            for (portIdx in 0 until info.outputPortCount) {
                device.openOutputPort(portIdx)?.let { port ->
                    port.connect(receiver)
                    openPorts.add(port)
                }
            }
            notifyCount()
        }, mainHandler)
    }

    private fun notifyCount() {
        val count = openDevices.size
        mainHandler.post { onDeviceCountChanged(count) }
    }
}
