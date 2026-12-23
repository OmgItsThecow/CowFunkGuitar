[English](README.md) | [Español](README.es.md)

# CowFunkGuitar

Un instrumento Android de baja latencia basado en reproducción de samples para guitarra rítmica funk, construido con **Kotlin (Jetpack Compose)** y **C++17 (NDK) + Google Oboe**.

## Descarga

- **Plataformas compatibles:** Android 8.0+ (`minSdk = 26`, `compileSdk = 35`) — `arm64-v8a`, `armeabi-v7a`, `x86_64`
- **Última versión:** [Releases de CowFunkGuitar (`v1.0.4`)](https://github.com/OmgItsThecow/CowFunkGuitar/releases/latest)
- **Artefacto:** APK de Android (`CowFunkGuitar-v<version>.apk`, firmado en debug, con actualización automática en la app)

## Características

- **Motor de reproducción de samples de baja latencia (`AudioEngine.cpp`):** Pool mono de 12 voces con interpolación lineal de cambio de tono, robo de voces sin clics y grupos de corte (choke) por cuerda (cuerdas D, G, B y E aguda, además de *chucks* y deslizamientos de traste). Las notas que siguen sonando se cortan limpiamente con un **fade-out lineal de 4 ms** cada vez que entra un *chuck* muteado o un silencio.
- **Auto-rasgueador de semicorcheas con precisión de sample:** El reloj del secuenciador corre directamente dentro del callback `onAudioReady` de Oboe, con rasgueos hacia abajo, hacia arriba, *chucks* muteados, silencios, swing, acentos de velocidad y micro-retardo configurable entre cuerdas (8–32 ms).
- **Chucks y deslizamientos de traste en round-robin:** Alterna entre tomas separadas de *chucks* muteados hacia abajo y hacia arriba, y dispara probabilísticamente ruidos cortos de deslizamiento sobre el traste en los cambios de acorde.
- **Mapeador de voicings de acordes funk (`FunkChordMapper.kt`):** Convierte pads de acordes o acordes MIDI entrantes (`m7`, `9`, `13`, `7sus4`) en disposiciones compactas sobre las 4 cuerdas agudas en lugar de tríadas amplias de piano.
- **Entrada MIDI USB / Bluetooth (`MidiInputHandler.kt`):**
  - **C2–D2 (MIDI 36–38):** Keyswitches para presets de groove
  - **D#2 (MIDI 39):** *Down-chuck* muteado manual
  - **E2 (MIDI 40):** Silenciar / cortar (choke) todas las cuerdas
  - **F2+ (MIDI 41+):** Notas individuales o acordes sostenidos mapeados a voicings funk en las 4 cuerdas agudas
- **Cadena de efectos funk en tiempo real (`FunkFx.h`):**
  1. Auto-wah controlado por seguidor de envolvente (biquad pasabanda resonante)
  2. Compresor rápido de picos con ganancia de compensación (makeup gain)
  3. IR de gabinete de guitarra limpio 1x12 de 64 taps (convolución FIR sin asignaciones dinámicas)
  4. Chorus mono a estéreo para amplitud estéreo en la etapa de salida
- **Importación de paquetes de samples WAV personalizados en la app (`SamplePackManager.kt`):** Toca `WAV+` en el encabezado para importar tus propias grabaciones WAV mono de 16 bits directamente en tu teléfono sin recompilar el APK.
- **Actualizador automático en la app (`AndroidAppUpdater.kt`):** Comprueba automáticamente GitHub Releases al iniciar (o manualmente desde la insignia de versión) y descarga/instala nuevos APK.

## Directrices de Audio en Tiempo Real (No Violar)

Al extender este código base, mantén intactas estas reglas:
1. **Sin temporizadores de audio en el hilo de UI:** Nunca programes rasgueos de semicorcheas con `delay()` de Kotlin ni `Handler.postDelayed()`. La temporización debe mantenerse contada por samples dentro de `onAudioReady`.
2. **Sin asignaciones, bloqueos ni logging en el hilo de audio:** Evita `new`, `malloc`, redimensionar `std::vector`, mutexes y llamadas de log en `onAudioReady`. Usa `SpscQueue` para eventos discretos de UI a audio y `std::atomic` para parámetros continuos.
3. **Mantén los samples fuente en PCM mono de 16 bits:** Las guitarras eléctricas reales son mono antes de los efectos estéreo. Mantén los archivos WAV en mono de 16 bits (44.1 o 48 kHz), limita la polifonía a 6–12 voces y usa chorus/reverb estéreo en la etapa de salida para la amplitud.

## Formato del Paquete de Samples

Los samples integrados se encuentran en `app/src/main/assets/samples/` (sin comprimir en el APK, ~1.4 MB en total) y pueden reemplazarse desde la app mediante `WAV+`:
- `note_<midi>.wav` — Notas individuales reales grabadas de una guitarra eléctrica Fender limpia (CC0-1.0, FreePats `electric-guitar-FSBS-clean`) mapeadas cada tercera menor (`50, 53, 56, 59, 62, 65, 68, 71, 74`), convertidas a WAV mono de 16 bits a 48 kHz.
- `chuck_down_0..3.wav` y `chuck_up_0..3.wav` — Rasgueos muteados multicuerda reales grabados de guitarra eléctrica (CC0-1.0, Karoryfer `shinyguitar`), 4 tomas en round-robin por dirección de rasgueo.
- `slide_0..1.wav` — Ruidos reales grabados de traste/liberación de guitarra eléctrica (CC0-1.0, Karoryfer `shinyguitar`).

Para regenerar los samples sintéticos de respaldo si es necesario:
```bash
python3 tools/generate_placeholder_samples.py
```

## Compilación y Configuración

Requisitos:
- Android Studio o Gradle `8.8+` con JDK `21`
- Android SDK API `35` (`compileSdk = 35`, `minSdk = 26`)
- Android NDK `27.0.12077973` + CMake `3.22.1`
- Google Oboe `1.9.3` (descargado automáticamente mediante Gradle Prefab)

```bash
gradle assembleDebug --no-daemon
```

El APK se genera en `app/build/outputs/apk/debug/app-debug.apk`. Las compilaciones automatizadas de CI y GitHub Releases se ejecutan mediante [`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml).

## Parte de la Cow Music Suite

Explora todas las aplicaciones de la suite en [omgitsthecow.github.io](https://omgitsthecow.github.io).
