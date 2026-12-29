<div align="center">

  <img src="assets/images/logo.webp" alt="Spotify Native Android Logo" width="120" height="120" />

  # Spotify Native Android
  
  **A full-stack music streaming app: a native Android client in Kotlin and Jetpack Compose, with its own cloud database, media storage and Python ingestion server.**

  <br />

  <!-- ── HERO PRODUCT LAUNCH VIDEO ── -->
  <a href="assets/demo/launch_video.mp4">
    <img src="assets/demo/launch_demo.gif" alt="Spotify Native Android Launch Video" width="94%" style="border-radius: 18px; border: 2px solid rgba(29, 185, 84, 0.4); box-shadow: 0 15px 40px rgba(0, 0, 0, 0.8), 0 0 30px rgba(29, 185, 84, 0.25);" />
  </a>

  <br />
  <p>
    <b>🎬 Product Launch Showcase (1080p HD)</b> • <a href="assets/demo/launch_video.mp4">▶ Play Video with Audio (MP4)</a> • <a href="assets/demo/launch_poster.jpg">🖼️ Poster Frame</a>
  </p>
  <br />

  [![Kotlin](https://img.shields.io/badge/Kotlin-2.0.20-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org/)
  [![Android](https://img.shields.io/badge/Android-API%2026%2B%20(Target%2035)-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://developer.android.com)
  [![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-BOM%202024.10-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
  [![AndroidX Media3](https://img.shields.io/badge/Media3%20ExoPlayer-1.4.1-FF6F00?style=for-the-badge&logo=google&logoColor=white)](https://developer.android.com/guide/topics/media/media3)
  [![Firebase](https://img.shields.io/badge/Firebase-Firestore%20%7C%20Auth-FFCA28?style=for-the-badge&logo=firebase&logoColor=black)](https://firebase.google.com/)
  [![Room DB](https://img.shields.io/badge/Room%20DB-SQLite%20Library-2E7D32?style=for-the-badge&logo=sqlite&logoColor=white)](https://developer.android.com/training/data-storage/room)
  [![License](https://img.shields.io/badge/License-Apache%202.0-blue?style=for-the-badge)](LICENSE)

  <p align="center">
    <a href="#-key-features">Key Features</a> •
    <a href="#%EF%B8%8F-system-architecture">Architecture</a> •
    <a href="#%EF%B8%8F-database-design">Database</a> •
    <a href="#%EF%B8%8F-tech-stack">Tech Stack</a> •
    <a href="#-getting-started">Getting Started</a> •
    <a href="#%EF%B8%8F-backend-ingestion-pipeline">Backend Pipeline</a> •
    <a href="#-security--credentials">Security</a>
  </p>

</div>

---

## 🌟 Overview

**Spotify Native Android** is a complete music streaming system, not only a player. It has three parts that work together:

1. **The Android app** (Kotlin and Jetpack Compose): playback, library, playlists, downloads, lyrics, search and listening stats.
2. **Its own cloud database and media storage:** every song, playlist, like and play count lives in the project's own Cloud Firestore database. Audio and covers are stored on Cloudinary.
3. **Its own Python server:** finds a song, checks that it isn't a duplicate, converts it, finds the right cover, uploads it and saves it to the database.

A local **Room (SQLite)** copy of the song library lets the app show songs before the network answers. The interface is inspired by Spotify, but the app doesn't use Spotify's API or catalogue.

---

## 🚀 Key Features

### 🎧 1. Audio Playback Engine
* **AndroidX Media3 ExoPlayer:** Background playback through a `MediaSessionService`, with lock screen and notification controls, audio focus handling, and automatic pause when headphones are unplugged.
* **Three-Step Audio Source:** Each song plays from its downloaded file if there is one, then from the on-phone cache, and only then from the network (`DownloadsFirstDataSource`).
* **Smart Buffering and Caching:** Loads up to 5 minutes ahead, keeps the last 60 seconds for quick rewinding, and keeps played audio in a 500 MB cache that removes the least recently used songs first.
* **Queue Control:** *Play next* and *Add to queue* on any song, also with shuffle on. The queue shows the real upcoming order, and songs can be removed from it. Songs you queued stay in the queue when you start another playlist.
* **Custom Shuffle Order:** `QueueShuffleOrder` starts from the current song and keeps queued songs right behind it, instead of placing them at random.
* **Resume After Restart:** The last song is remembered, so Play works from the notification or widget even after Android has closed the app.
* **Equalizer:** Eight presets, five bands and bass boost, opened from the player. The five sliders are mapped to whatever bands the phone has.
* **Sleep Timer:** 5, 10, 15, 30, 45 or 60 minutes, or the end of the track.
* **Shuffle and Repeat:** Repeat off, all or one.

### 🎨 2. Fluid Motion UI
* **Dynamic Colours:** Colours are extracted from each cover with `androidx.palette` and animated into the player, mini player, playlist headers and widget.
* **Expandable Player:** The mini player morphs into the full player with a drag gesture and spring physics. Swipe the cover to change songs.
* **Spotify Mix Typography:** Styled using the Spotify Mix typeface family (`Regular`, `Bold`, `Title Bold`, `Title Extrabold` and `Mono`).
* **Smooth Scrolling:** Long playlists scroll smoothly, with right-sized cover images and stable list items. Play count changes alone don't redraw the lists.
* **Animated Splash:** A Lottie intro that can be skipped with a tap.

### 🗄️ 3. Own Database with Offline-First Sync
* **Cloud Firestore Database:** Songs, playlists and each user's data are stored in the project's own database. See [Database Design](#%EF%B8%8F-database-design).
* **Instant Local Library:** Songs load from the Room (SQLite) copy first, then update when Firestore answers.
* **Live Sync:** One shared Firestore listener keeps every screen up to date. Only songs that changed are written to the local database.
* **Three-Step Song Lookup:** Songs are looked up in memory, then in Room, and only then in Firestore, in groups of 30.
* **Safe Deletes:** Deleting a song removes it from Firestore, Room, the phone's downloads, every playlist and Cloudinary. If the server is off, the file deletion is remembered and retried when the app next starts.

### 🧹 4. Library Management
* **Smart Duplicate Finder:** `SongDuplicateMatcher` cleans each title down to the song name (no "Official Video", "(From …)" or channel names), then only matches songs whose names agree **and** whose artist, film or length also agree. Remixes, covers, live, slowed and other versions are never treated as copies of the original. Each match is marked *Same song* or *Probably the same*, with the reason.
* **Duplicate Clean-Up:** The *Duplicates* button in All Songs lets you pick which copy to keep. The other copies are deleted from Firestore and Cloudinary, and the playlists and your likes that had them move to the kept copy.
* **Unreferenced Songs:** Finds songs that aren't in any playlist, then lets you add them all to one or delete them.
* **Private "All Songs" Lock:** Each user picks their own password for the All Songs page. Only a salted PBKDF2 hash of it is stored, on the phone.
* **Playlist Editing:** Create, rename, describe and delete playlists, reorder songs, and find or sort songs inside a playlist by title, artist, album or recently added.
* **Multi-Select:** Long-press to select several songs, then copy, move or remove them together.
* **Movable Playlists:** Every playlist, including Liked Songs and Downloads, can be dragged into your own order. The order is saved to your account.
* **List or Grid View:** Switch how the library is shown.

### 📥 5. Smart Ingestion Engine
* **Automated Audio Ingestion:** A Python server powered by `yt-dlp` and FFmpeg finds a song, converts it to 256 kbps AAC (M4A) and uploads the audio and cover at the same time.
* **Search or Batch Add:** Search from the app, or paste a list of songs (`Title, Artist` on each line) and add them all to a playlist, with the status of each one.
* **Checked Cover Art:** `covers.py` looks for the cover on Apple Music and accepts it only when it is confirmed to be the same song. Covers are saved as 1000x1000 squares.
* **YouTube Cover Fallback:** If Apple Music has no confirmed match, the official audio video's album art is used, then the song's own YouTube picture, shown whole on a blurred square background. A cover that can't be checked is refused.
* **Duplicate Check on Every Add:** The server uses the same matching rules as the app (`dedup.py`) and refuses a song that is surely already in the library, before downloading it. If the length is only known after downloading, it checks again before uploading.
* **"Already in Your Library" Check:** When adding songs, search results show *✓ Already in your library* or *Might be in your library*. For a song you already have, *Use the one I have* adds your existing copy to the playlist instead of downloading it again; *Add a second copy* is still possible.
* **Waiting List:** Songs can be saved while the server is off: share a video from YouTube to the app, or type a name in Smart Ingestion. The server adds them one by one when it next starts (`waiting_list.py`), and the *Waiting* tab shows the status of each one. A song that fails is tried 3 times, and only accounts whose app has the server key are read.
* **Protected Server:** Every request that does work needs the secret `INGEST_API_KEY`. Uploads get unique names, and files left by failed saves, deleted songs and replaced covers are removed from Cloudinary.
* **Runs Anywhere:** Use it on a PC, a home server or an Android phone with Termux, over local Wi-Fi or a permanent Ngrok address. The app shows whether the server is online and lets you change its address.
* **Desktop Server Manager:** A Windows control panel (`spotify_server_control.py`) starts and stops the server and tunnel, shows live logs and checks that the server is healthy. It can also start with Windows.

### 💚 6. Everyday Listening
* **Home:** Recently played songs, a daily song from each playlist, artist stations and your Wrapped.
* **Search:** Results appear as you type, ranked by how well the title, artist or album matches, with recent searches saved to your account.
* **Liked Songs:** Every liked song on one page, newest first.
* **Offline Downloads:** Save songs or whole playlists to the phone with their covers and lyrics. WorkManager continues downloads in the background, retries failed ones and checks that each file is complete.
* **Synced Lyrics:** Lyrics that follow the song, with tap-to-seek. Provided by [LRCLIB](https://lrclib.net), which receives the song's title and artist. The app checks the title, artist and length before using them, and saves them for offline use.
* **Album Pages:** See and play the songs from one album.
* **Sharing:** Share a song with a YouTube link, or a playlist as a song list.
* **Home Screen Widget:** Shows the cover, title and artist with previous, play/pause and next buttons, which also work when the app is closed.
* **Fair Play Counts:** A play counts after 30 seconds, or half of a shorter song, so skipped songs don't count. Plays made offline are sent later.
* **Top Songs and Top Artists:** Your most played songs and artists, updated live.
* **Your Wrapped:** Story slides built from your play counts (total plays and minutes, your top artist, top songs and top artists), ending with a card you can share.
* **Accounts:** Sign up or sign in with email, or continue as a guest.

### 🧪 7. Experimental: Vocal Reduction
* `VocalSuppressionAudioProcessor` lowers centre-panned vocals between 120 Hz and 12 kHz, using a 4096-point Short-Time Fourier Transform (STFT) with 75% overlap.
* **It is in the source code but not yet connected to the player**, so there is no karaoke button in the app today. It comes from another open-source project; see [License](#-license).

---

## 🏗️ System Architecture

```mermaid
graph TD
    subgraph "Android App (Kotlin + Compose)"
        UI["Jetpack Compose UI"]
        Repo["FirebaseRepository<br/>shared StateFlows"]
        Conn["PlayerConnection<br/>queue, sleep timer"]
        Room[("Room (SQLite)<br/>song library copy")]
        Service["MediaPlaybackService<br/>Media3 ExoPlayer"]
        Source["DownloadsFirstDataSource"]
        Files[("Downloaded songs")]
        Cache[("500 MB audio cache")]
        Widget["Home screen widget"]

        UI --> Repo
        UI --> Conn
        Repo <--> Room
        Conn --> Service
        Widget <--> Service
        Service --> Source
        Source -->|first: downloaded| Files
        Source -->|then: cached| Cache
    end

    subgraph "Cloud"
        FS[("Cloud Firestore<br/>tracks, playlists, users")]
        CDN[("Cloudinary<br/>AAC audio and covers")]
        LRC["LRCLIB<br/>lyrics"]
    end

    subgraph "Python Server (PC or Termux)"
        Tunnel["Ngrok tunnel or local Wi-Fi"]
        API["Flask API<br/>API key required"]
        Dedup["dedup.py<br/>duplicate check"]
        Media["yt-dlp + FFmpeg"]
        Covers["covers.py<br/>cover check"]

        Tunnel --> API
        API --> Dedup
        API --> Media
        API --> Covers
    end

    Repo <-->|live sync| FS
    Service -->|play counts, history| FS
    Cache -->|last: stream| CDN
    UI --> LRC
    UI -->|search, add| Tunnel
    Media -->|audio| CDN
    Covers -->|cover| CDN
    API -->|song details| FS
```

### How adding a song works
1. The app searches through the server and marks songs you already have.
2. The server checks the database for the same recording.
3. It downloads the audio and converts it to 256 kbps AAC.
4. If the length wasn't known before, it checks for duplicates again.
5. The audio and the checked cover are uploaded to Cloudinary together.
6. The song is saved in Firestore and added to the chosen playlist. If saving fails, the uploaded files are removed.
7. The app's live listener receives the new song and saves it in Room.

With the server off, the song goes to the waiting list in Firestore instead. When the server starts, it sends each waiting song through steps 2–7.

---

## 🗃️ Database Design

### Cloud Firestore
Songs and playlists are shared by everyone using the same Firebase project. Likes, play counts and history belong to each user.

```
tracks/{trackId}            title, artist, album, secure_url, imageUrl, duration_ms, video_id,
                            playCount, addedAt, audio_public_id, cover_public_id,
                            title_lc, artist_lc, alias_keys (for duplicate checks)
playlists/{playlistId}      name, description, imageUrl, owner, trackIds[], createdAt
users/{uid}                 name, email, playlistOrder[]
  ├── likedSongs/{trackId}      likedAt
  ├── playCounts/{trackId}      count
  ├── recentlyPlayed/{trackId}  trackId, playedAt
  ├── recentSearches/{trackId}  trackId, searchedAt
  └── songRequests/{requestId}  title, artist, videoId, playlistId, status, message, attempts, createdAt
```

### On the phone

| Storage | What it holds |
| :--- | :--- |
| **Room** (`spotify_cache.db`) | `cached_songs` table: id, title, artist, album, cover link, audio link, length and play count |
| **Audio cache** | Up to 500 MB of streamed audio |
| **Image cache** | Up to 250 MB of covers |
| **Downloads folder** | Songs saved for offline listening, left out of phone backups |
| **Lyrics folder** | One saved lyrics file per song |
| **SharedPreferences** | Last song, equalizer, playlist order, server address and the hashed All Songs password |

### Maintenance tools
Scripts in `database/edits/` export the song list to CSV, import corrected titles and artists, and upgrade older cover links.

---

## 🛠️ Tech Stack

| Category | Technologies / Libraries |
| :--- | :--- |
| **Language** | Kotlin 2.0.20 (Android app), Python 3.11+ (server) |
| **UI Framework** | Jetpack Compose (BOM 2024.10.00), Material 3 |
| **Audio Engine** | AndroidX Media3 1.4.1 (ExoPlayer, MediaSession, OkHttp DataSource), Android Equalizer and BassBoost |
| **Async & State** | Kotlin Coroutines, Flow and StateFlow |
| **Local Storage** | AndroidX Room 2.6.1 (SQLite, with the KSP compiler) |
| **Background Work** | WorkManager 2.9.1, foreground media service |
| **Cloud Services** | Firebase Firestore and Authentication, Cloudinary media storage |
| **Networking** | OkHttp 4.12.0 |
| **Image Loading** | Coil 3.0.4 with OkHttp Network Layer |
| **Aesthetics** | AndroidX Palette KTX, Lottie Compose, Spotify Mix Typography |
| **Backend** | Flask, yt-dlp, FFmpeg, Pillow, Mutagen, Firebase Admin SDK |
| **Tools** | Ngrok, Tkinter (desktop server manager), Termux |

---

## 📂 Project Structure

```
Spotify_Native_Android/
├── app/
│   ├── build.gradle.kts                # App-level dependencies & compiler flags
│   ├── google-services.json.example    # Firebase configuration template
│   ├── proguard-rules.pro              # Code shrinking & optimization rules
│   └── src/main/
│       ├── AndroidManifest.xml         # Permissions, media service & widget
│       ├── kotlin/com/example/spotify_clone/
│       │   ├── MainActivity.kt         # Single activity: splash, sign-in, main screen
│       │   ├── SpotifyApp.kt           # App start-up & image loading setup
│       │   ├── data/
│       │   │   ├── downloads/          # Offline downloads (WorkManager)
│       │   │   ├── local/              # Room database, DAO & entity
│       │   │   ├── lyrics/             # Finds, checks & saves lyrics
│       │   │   ├── models/             # Song, Playlist & Artist models
│       │   │   └── remote/             # Firestore repository & ingestion server client
│       │   ├── playback/
│       │   │   ├── MediaPlaybackService.kt     # Media3 playback service
│       │   │   ├── PlayerConnection.kt         # Connects the UI to the player, queue & sleep timer
│       │   │   ├── DownloadsFirstDataSource.kt # Plays downloaded files before streaming
│       │   │   ├── PlayHistoryRecorder.kt      # Play counts & recently played
│       │   │   ├── QueueShuffleOrder.kt        # Shuffle that respects the queue
│       │   │   └── audio/              # Equalizer & experimental vocal reduction
│       │   ├── ui/
│       │   │   ├── components/         # Mini player, player sheet, dialogs & option sheets
│       │   │   ├── screens/            # Home, Search, Library, Player, Lyrics, Wrapped, Ingestion…
│       │   │   └── theme/              # Colours, typography & cover colour extraction
│       │   ├── widget/                 # Now Playing home screen widget
│       │   └── utils/                  # Duplicate matcher, playlist order, sharing, library lock
│       └── res/                        # Drawables, fonts, icons, widget layout, Lottie animation
├── assets/                             # Brand assets, demo video, fonts & animations
├── cloud_functions/                    # Python ingestion server
│   ├── main.py                         # Flask API: search, add, delete & refresh covers
│   ├── covers.py                       # Finds and checks the right cover for each song
│   ├── dedup.py                        # Duplicate matching rules (same as the app)
│   ├── waiting_list.py                 # Adds songs that were saved while the server was off
│   ├── fix_existing_covers.py          # Upgrades covers of songs already in the library
│   ├── requirements.txt                # Python dependencies
│   ├── README_DEPLOY.md                # 24/7 PC & Termux server deployment guide
│   └── .env.example                    # Server environment variable template
├── database/
│   ├── firebase-key.json.example       # Firebase Admin SDK credentials template
│   └── edits/                          # CSV export/import & cover maintenance scripts
├── spotify_server_control.py           # Desktop server manager
├── Spotify_Server_Manager.bat          # Opens the server manager
├── run_ngrok_backend.bat               # Starts the server and tunnel
├── enable_autostart.bat                # Starts the server with Windows
├── build.gradle.kts                    # Root Gradle build script
├── settings.gradle.kts                 # Project repositories and plugin management
└── README.md                           # Project documentation
```

---

## 🚦 Getting Started

### 📋 Prerequisites
* **Android Studio Ladybug (2024.2+)** or newer
* **JDK 17** configured in Android Studio Gradle settings
* **Android SDK 35** (Minimum SDK supported: Android 8.0 / API 26)
* A physical Android device or emulator with Google Play Services
* Your own **Firebase** project, plus a **Cloudinary** account if you want to add songs

### ⚙️ Installation & Setup

#### 1. Clone the Repository
```bash
git clone https://github.com/JoyalJose54/Spotify_Native_Android.git
cd Spotify_Native_Android
```

#### 2. Configure Firebase
1. Navigate to your [Firebase Console](https://console.firebase.google.com/) and create a new project.
2. Add an Android app with the package name:
   ```
   com.example.spotify_clone
   ```
3. Download the generated `google-services.json` file.
4. Place it inside the `app/` directory:
   ```bash
   cp /path/to/downloaded/google-services.json app/google-services.json
   ```
   *(A reference template is provided at `app/google-services.json.example`)*
5. In **Authentication**, turn on the **Email/Password** and **Anonymous** sign-in methods.
6. Create a **Cloud Firestore** database and write security rules for it. This repository doesn't include rules, so don't leave the database open to everyone.

#### 3. Build & Run
Open the project directory in Android Studio:
```bash
# Or build directly via Gradle command line:
./gradlew installDebug
```
A new database is empty, so set up the ingestion server below to add your first songs.

---

## ⚙️ Backend Ingestion Pipeline

The server in `cloud_functions/` finds, converts, tags and uploads songs. It needs Python 3.11+, FFmpeg and Node.js:

1. **Navigate to the backend directory:**
   ```bash
   cd cloud_functions
   ```
2. **Install Python dependencies:**
   ```bash
   pip install -r requirements.txt
   ```
3. **Configure Environment Variables:**
   ```bash
   cp .env.example .env
   ```
   Provide your Cloudinary credentials and Firebase Admin private key path:
   ```ini
   CLOUDINARY_CLOUD_NAME=your_cloud_name
   CLOUDINARY_API_KEY=your_api_key
   CLOUDINARY_API_SECRET=your_api_secret
   FIREBASE_CREDENTIALS_JSON=../database/firebase-key.json
   INGEST_API_KEY=your_long_random_key
   ```
   Put the same key in `local.properties` as `server.key=your_long_random_key`, then rebuild the app. The server refuses requests without it.
4. **Set your tunnel address (optional):** Copy `ngrok_domain.txt.example` to `ngrok_domain.txt` and put your Ngrok domain in it.
5. **Start the Backend:**
   * **Windows:** Double-click `Spotify_Server_Manager.bat` for the control panel, or `run_ngrok_backend.bat` for the server and tunnel only.
   * **Linux / macOS:** Run `python main.py`.
   * **24/7 Mobile Termux Deployment:** See [cloud_functions/README_DEPLOY.md](cloud_functions/README_DEPLOY.md).
6. **Connect the app:** Open *Smart Ingestion*, tap the server status badge and enter your server's address.

### Server API
Every request except a basic `/ping` needs the key in an `X-Api-Key` header.

| Endpoint | What it does |
| :--- | :--- |
| `GET /ping` | Checks that the server is running |
| `GET /search?q=` | Searches for songs to add |
| `GET /preview?video_id=` | Returns a preview audio link |
| `POST /ingest` | Checks for duplicates, then converts, uploads and saves a song |
| `POST /delete` | Removes a song, its playlist entries and its files |
| `POST /refresh_cover` | Finds a better cover for a song already in the library |

---

## 🔐 Security & Credentials

* **Secrets Stay Out of Git:** API keys, service account certificates and environment files are excluded via `.gitignore`.
* **Example Templates:** Secret configuration files have a matching `.example` file (`google-services.json.example`, `firebase-key.json.example`, `.env.example`).
* **Protected Server:** The API key is compared in constant time, and a server without a key refuses every request that does work.
* **Know the Limit:** The server key is built into the app, so only share your APK with people you trust.
* **Hashed Library Password:** PBKDF2 with a random salt and 120,000 rounds.
* **Never commit:**
  * `google-services.json`
  * `firebase-key.json`
  * `.env`
  * `local.properties`
  * `*.keystore` / `*.jks`
  * `yt_cookies.txt` or any other cookie file

---

## 🚧 Current Limitations

* *Continue with Google* currently signs you in as a guest.
* *Blend*, the filter chips on Home and in the library, and the notification, history and settings buttons are design placeholders.
* Vocal reduction isn't connected to the player yet.
* Release builds are signed with the debug key, so set up your own signing key before publishing.

---

## 🤝 Contributing

Contributions, feedback, and pull requests are welcome!
1. Fork the Project
2. Create your Feature Branch (`git checkout -b feature/AmazingFeature`)
3. Commit your Changes (`git commit -m 'Add some AmazingFeature'`)
4. Push to the Branch (`git push origin feature/AmazingFeature`)
5. Open a Pull Request

---

## 📄 License

This project is licensed under the Apache License 2.0. See the [LICENSE](LICENSE) file for details.

**Third-party work:** `VocalSuppressionAudioProcessor.kt` comes from the Convx Project and is licensed under GPL-3.0, not Apache 2.0. The expandable player's motion is also modelled on Convx.

This is an independent learning project. It isn't affiliated with or endorsed by Spotify, and the Spotify name, logo and fonts belong to their owners. Only add music you have the right to use.

<div align="center">
  <sub>Crafted for pure musical performance & native fluidity.</sub>
</div>
