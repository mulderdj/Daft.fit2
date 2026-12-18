# DAFT.fit (Android)

DAFT.fit is a local-first indoor cycling training and telemetry app built natively for Android with Kotlin, Jetpack Compose, Room, DataStore, and Android Bluetooth LE.

## Features

- **Live Ride Dashboard**: Real-time 1 Hz cycling telemetry (1s/3s power, power zone coloring, W/kg, %FTP, heart rate, cadence, speed, distance, elapsed time, lap counter), Big Numbers display mode, live Power/HR/W′bal chart, and ERG / Resistance / Slope trainer control.
- **Sports Science Analytics**: Normalized Power (NP), Intensity Factor (IF), TSS, Variability Index (VI), xPower, BikeScore, Skiba differential W′bal & Time to Empty, match counter, aerobic/anaerobic TISS, 7-zone distribution, and 7 peak power durations (5s–60m).
- **Structured Workouts & Test Protocols**: Built-in DAFT.fit structured workout library, 4 physiological test protocols (Ramp Test, 3+12 min CP & W′ Test, 20 min FTP Test, Sprint Test), custom interval workout builder, and 14-day training calendar.
- **Training Load, Readiness & Rider Model**: 42-day CTL / 7-day ATL / TSB Performance Management Chart with 28-day planned forecast, morning health logging (HRV, Resting HR, Sleep, Body Battery) with adaptive readiness recommendations, 90-day Mean-Maximal Power curve, Critical Power & W′ fit, and Allen & Coggan power profile.
- **Bluetooth LE & Simulator**: Native Android `BluetoothLeScanner` + `BluetoothGatt` integration for FTMS smart trainers (`0x1826`), Cycling Power meters (`0x1818`), and Heart Rate straps (`0x180D`), plus a physics-based Simulated Rider mode for hardware-free testing.
- **Appearance**: Dark, Light, and high-contrast Outdoor themes across 5 DAFT.fit color palettes (DAFT, Slate, Carbon Volt, Alpine Forest, Velodrome Crimson).

## Local-First Storage

All rides, planned workouts, custom workouts, health entries, and rider profile settings are stored locally on-device using Room and DataStore Preferences.
