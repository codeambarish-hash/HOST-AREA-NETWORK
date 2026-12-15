# 📡 HAN – Host Area Network

### Know Your Network. Wherever You Are.

HAN (Host Area Network) is an advanced network monitoring and diagnostics application designed to help users monitor network performance, analyze signal strength, measure internet speed, diagnose connectivity issues, and maintain historical network records.

Built with a focus on real-time monitoring, reliable measurements, offline storage, and a clean user experience.

---

## 🚀 Features

### 📊 Real-Time Network Monitoring

- Monitor Wi-Fi signal strength in real time.
- Monitor cellular network signal strength.
- Identify current network type (Wi-Fi / Mobile Data).
- Track network connectivity status.
- Detect network disconnections and reconnections.
- Display signal quality indicators.

### ⚡ 8-Second Internet Speed Test

- Measure actual download speed.
- Measure actual upload speed.
- Run independent 8-second download and upload tests.
- Calculate the arithmetic mean of measured speed samples.
- Display only the final average speed.
- Measure ping and jitter where supported.
- Save completed speed test results.

### 📶 Wi-Fi Analyzer

- Analyze Wi-Fi signal strength (dBm).
- View SSID when accessible.
- Monitor Wi-Fi frequency and channel information.
- View available connection details.
- Identify weak signal conditions.

### 📱 Mobile Signal Analyzer

- Monitor cellular signal strength.
- Detect available mobile network technology.
- Display supported LTE and 5G signal metrics.
- Identify unavailable or weak cellular connections.

### 🛠️ Network Optimization

- Refresh network measurements.
- Recheck internet connectivity.
- Diagnose network availability.
- Identify weak signal conditions.
- Provide network recovery suggestions.
- Guide users through supported system settings for network reconnection.

### 📍 My Signal Places

- Save measurements for named places.
- Maintain separate historical records for each place.
- Compare network performance between saved places.
- Review previous signal and speed measurements.

### 🩺 Network Diagnostics

- Check internet connectivity.
- Identify connection problems.
- Monitor network stability.
- Display diagnostic results.
- Provide short and meaningful status notifications.

### 🗂️ Local History & Offline Storage

- Store historical diagnostics using Room Database.
- Maintain timestamped network measurements.
- Access previous records without internet.
- Review speed test history.
- Filter historical measurements.
- Export records in CSV and JSON formats.

### 🔔 Smart Notifications

- No Wi-Fi signal.
- No mobile signal.
- No internet connection.
- Weak Wi-Fi signal.
- Weak mobile signal.
- Connection restored.
- Network unavailable.
- Speed test completed.

Minimalist notifications provide quick feedback without unnecessary information.

---

## 🧰 Tech Stack

| Technology                  | Purpose                         |
| --------------------------- | ------------------------------- |
| Kotlin                      | Primary programming language    |
| Jetpack Compose             | Android UI development          |
| Material 3                  | UI components and design        |
| Room Database               | Local historical data storage   |
| Kotlin Coroutines           | Asynchronous operations         |
| Kotlin Flow                 | Reactive data updates           |
| MVVM                        | Application architecture        |
| Android ConnectivityManager | Network connectivity monitoring |
| WifiManager                 | Wi-Fi information               |
| TelephonyManager            | Cellular network information    |

---

## 🏗️ Architecture

HAN follows the MVVM architecture with a repository-based data layer.

```text
HAN
│
├── Presentation Layer
│   ├── Screens
│   ├── Components
│   └── ViewModels
│
├── Domain / Business Logic
│   ├── Network Monitoring
│   ├── Speed Test Engine
│   ├── Diagnostics
│   └── Optimization
│
├── Data Layer
│   ├── Repositories
│   ├── Room Database
│   ├── DAO
│   └── Entities
│
└── Android Platform APIs
    ├── ConnectivityManager
    ├── WifiManager
    └── TelephonyManager
```

---

## 🔒 Privacy & Data Storage

- Local-first application architecture.
- Historical diagnostics stored on-device.
- Room Database for persistent local storage.
- No mandatory login or registration.
- No cloud database dependency.
- Network measurements are not automatically uploaded as personal history.

---

## 📱 Application Screenshots

Add your actual application screenshots below.

| Dashboard                          | Wi-Fi Analyzer                 |
| ---------------------------------- | ------------------------------ |
| \<!-- Add dashboard screenshot --> | \<!-- Add Wi-Fi screenshot --> |

| Speed Test                          | Network Diagnostics                  |
| ----------------------------------- | ------------------------------------ |
| \<!-- Add speed test screenshot --> | \<!-- Add diagnostics screenshot --> |

| My Signal Places                | History                          |
| ------------------------------- | -------------------------------- |
| \<!-- Add places screenshot --> | \<!-- Add history screenshot --> |

---

## ⚙️ Installation

### Option 1 – Download Release

1. Open the GitHub Releases section.
2. Download the latest available APK.
3. Install the APK on your Android device.
4. Grant the requested permissions when using relevant features.

**Releases:** [HAN Releases](../../releases)

### Option 2 – Run from Source

1. Clone the repository:

```bash
git clone <YOUR_REPOSITORY_URL>
```

2. Open the project in Android Studio.

3. Allow Gradle to synchronize.

4. Connect an Android device or start an emulator.

5. Run the application.

---

## ⚠️ Important Notes

- Some Wi-Fi and cellular measurements depend on Android version, hardware, permissions, and manufacturer restrictions.
- Detailed 5G metrics may not be supported on every device.
- Internet speed testing requires reachable test endpoints.
- Speed test results depend on the network conditions and test server.
- Airplane Mode cannot be automatically toggled by ordinary third-party Android applications; supported system settings and user interaction are required.

---

## 🎯 Project Goal

The goal of HAN is to provide users with a practical network intelligence tool that combines real-time signal monitoring, internet speed testing, network diagnostics, optimization guidance, and historical performance tracking in one application.

---

## 👨‍💻 Developed By

**AMBARISH SJ**

AI & Data Science Student | Developer | AI Enthusiast

**Organization:** INVICTUS Technology Ltd Pvt
**Location:** Madurai, Tamil Nadu, India (MDU)

---

## 📜 License

Add your chosen open-source license here.

---

\<p align="center">   \<b>HAN – Host Area Network\</b>\<br/>   Know Your Network. Wherever You Are.   \<br/>\<br/>   Developed with ❤️ by AMBARISH\<br/>   INVICTUS Technology Ltd Pvt \</p>
