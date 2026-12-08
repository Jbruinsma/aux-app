# Aux backend architecture

Spring Boot (Java 25) on port 5000, SQLite via Hibernate + Flyway, media in Cloudflare R2, email via Resend.

Colors: blue = client, green = controllers, purple = services / app, orange = storage, teal = external APIs, gray = CI and request filters, red = errors.

## 1. System and deployment

```mermaid
flowchart LR
    client["Frontend<br/>web + iOS/Android"]

    subgraph gh["GitHub Actions"]
        apidocs["api-docs.yml<br/>PRs: regenerate OpenAPI"]
        deploy["deploy.yml<br/>main: build + deploy"]
    end

    subgraph vm["OCI VM · /opt/aux"]
        app["aux.jar :5000<br/>systemd 'aux'"]
        db[("aux.db<br/>SQLite")]
    end

    subgraph r2["Cloudflare R2"]
        pub[("Public bucket<br/>images")]
        priv[("Private bucket<br/>audio")]
    end

    resend["Resend<br/>email"]

    client -- "REST + JWT" --> app
    client -- "images" --> pub
    client -- "signed URL" --> priv
    app --> db
    app --> pub
    app -- "upload + presign" --> priv
    app --> resend
    deploy -- "ssh" --> app

    classDef client fill:#2563eb,stroke:#1e40af,color:#fff
    classDef app fill:#7c3aed,stroke:#5b21b6,color:#fff
    classDef data fill:#c2410c,stroke:#9a3412,color:#fff
    classDef external fill:#0f766e,stroke:#115e59,color:#fff
    classDef ci fill:#475569,stroke:#334155,color:#fff
    class client client
    class app app
    class db,pub,priv data
    class resend external
    class apidocs,deploy ci
    style gh fill:transparent,stroke:#64748b
    style vm fill:transparent,stroke:#7c3aed
    style r2 fill:transparent,stroke:#c2410c
```

Secrets live in `/opt/aux/.env` on the VM. `deploy.yml` runs on pushes to `main` that touch `backend/**`.

## 2. Request pipeline

Every request passes these steps in order. Any exception ends up in `AuxErrorHandler`, which returns `AuxServerError` JSON.

```mermaid
flowchart LR
    req["Request"] --> cors["CORS"] --> rl["RateLimiter"] --> auth["CurrentUserResolver"] --> ctrl["Controller"] --> svc["Service"] --> repo["Repository"] --> db[("SQLite")]
    ctrl -. "exception" .-> err["AuxErrorHandler"]

    classDef client fill:#2563eb,stroke:#1e40af,color:#fff
    classDef pipeline fill:#475569,stroke:#334155,color:#fff
    classDef controller fill:#15803d,stroke:#166534,color:#fff
    classDef service fill:#7c3aed,stroke:#5b21b6,color:#fff
    classDef data fill:#c2410c,stroke:#9a3412,color:#fff
    classDef error fill:#b91c1c,stroke:#991b1b,color:#fff
    class req client
    class cors,rl,auth pipeline
    class ctrl controller
    class svc service
    class repo,db data
    class err error
```

| Step | What it does |
|---|---|
| CORS (`WebConfig`) | Allows any origin |
| `RateLimiter` | Per-IP token bucket: 120/min default, 10/min on `/api/auth/**`, 20/min for multipart uploads |
| `CurrentUserResolver` | Fills `@CurrentUser` / `@OnboardingUser` / `@OptionalCurrentUser` params: verifies the JWT, loads the user, blocks accounts that have not finished onboarding |
| `AuxErrorHandler` | Maps `AuxException`, validation, DB, and unexpected errors to `AuxServerError` |

## 3. Controllers and services

```mermaid
flowchart LR
    authC["AuthController"]
    plC["PlaylistController"]
    pieceC["MusicPieceController"]
    userC["UserController"]
    artistC["ArtistController"]
    albumC["AlbumController"]

    session["SessionService"]
    otp["OtpService"]
    members["PlaylistMembersService"]
    plsvc["PlaylistService"]
    playback["PlaybackEventService"]
    onboard["OnboardingService"]
    uname["UsernameService"]
    upload["UploadService"]
    album["AlbumService"]
    email["EmailService"]

    r2[("R2")]
    resend["Resend"]

    authC --> session & otp
    plC --> members
    pieceC --> playback & upload
    userC --> playback & onboard & uname & upload
    artistC --> upload
    albumC --> album
    pieceC --> album
    album --> upload
    members -. "extends" .-> plsvc
    members --> email
    otp --> email
    onboard --> uname & upload
    plsvc --> upload
    upload --> r2
    email --> resend

    classDef controller fill:#15803d,stroke:#166534,color:#fff
    classDef service fill:#7c3aed,stroke:#5b21b6,color:#fff
    classDef data fill:#c2410c,stroke:#9a3412,color:#fff
    classDef external fill:#0f766e,stroke:#115e59,color:#fff
    class authC,userC,artistC,albumC,pieceC,plC controller
    class session,otp,onboard,uname,playback,members,plsvc,upload,email,album service
    class r2 data
    class resend external
```

Repositories are left out to keep lines readable: every controller and service reads and writes SQLite through them. `CoreController` uses only repositories, so it is not shown. Controllers read repositories directly for simple lookups; services hold anything with rules or side effects.

| Controller | Base path | Covers |
|---|---|---|
| `AuthController` | `/api/auth` | Register, login, refresh, logout, password reset, email change |
| `UserController` | `/api/users` | Onboarding, profile, settings, follows, last playback, live event stream, account deletion |
| `CoreController` | `/api/core` | User list, top pieces, search |
| `ArtistController` | `/api/artists` | Artists, artist images, favorites, an artist's pieces |
| `AlbumController` | `/api/albums`, `/api/artists/{id}/albums` | An artist's albums, find or create, edit, delete, an album's pieces, a user's top albums |
| `MusicPieceController` | `/api/music-pieces` | List, upload, edit, details, discover, stream, report plays |
| `PlaylistController` | `/api/playlists` | Playlists, tracks, saves, members, invites, play queue |
| `NotificationController` | `/api/notifications` | Notification pages, mark read |
| `TagController` | `/api/tags` | Tag suggestions |

| Service | Job |
|---|---|
| `SessionService` | Issues and verifies session JWTs (HS256, 1 hour; `sid` claim names the session) |
| `RefreshTokenService` | Single-use refresh tokens (30 days, sliding, stored hashed) that trade for a new JWT; reuse after 30 s ends the session |
| `OtpService` | Email codes for password and email changes, stored as bcrypt hashes |
| `OnboardingService` | Walks new accounts through onboarding steps |
| `UsernameService` | Username rules, reserved names, `ProfanityFilter` |
| `PlaybackEventService` | Signed single-use play tokens; credits only listening time the server can bound |
| `CompatibilityService` | Musical compatibility 0-100 for the `matches` event and profiles; see `docs/compatibility.html` |
| `PlaylistService` | Abstract base: visibility, tracks, saves, queue paging, seeded shuffle |
| `PlaylistMembersService` | Extends `PlaylistService`: invites, permissions, leaving |
| `UploadService` | Re-encodes images to WebP, strips MP3s to audio frames, R2 storage, signed audio URLs |
| `YoutubeImportService` | Testers and admins only, behind `AUX_YOUTUBE_IMPORT_ENABLED`: turns a YouTube link into an MP3 with yt-dlp in the background (in-memory jobs); `/create` takes the `importId` in place of a file. Accepts only YouTube video URLs, and yt-dlp only gets a URL rebuilt from the video id |
| `EmailService` | Sends mail through Resend |
| `TagService` | Tag rules and setting a piece's or playlist's tags |
| `AlbumService` | Album rules: who can edit, which album and cover a piece ends up with, keeping shared covers in sync, track order |
| `AlbumCatalogService` | Fills in album track numbers the MP3 tags didn't have, from Apple's public iTunes catalog: one background lookup per album (one call every 3.5 s), tracklist stored in `album_catalog_tracks`, pieces matched by title |
| `RecommendationService` | Music like a piece, for `/discover` |
| `NotificationService` | Notification pages and read state |
| `LiveEventService` | Open event streams; pushes fresh sections after data changes |
| `NowPlayingService` | What each user's player last reported (in memory), and when they were last active |
| `FriendsService` | The friends list as one viewer sees it: live state, listening privacy, `lastActiveAt` |
| `ListenAlongService` | Who's listening along with whom (in memory); sends the `friends`, `listen-along` and `listeners` events and ends sessions |
| `AccountService` | Deletes an account and everything the user had |

## 4. Playback flow

```mermaid
sequenceDiagram
    box rgba(37,99,235,0.15) Client
        participant C as Client
    end
    box rgba(21,128,61,0.15) Controllers
        participant PC as PlaylistController
        participant MC as MusicPieceController
    end
    box rgba(124,58,237,0.15) Services
        participant PB as PlaybackEventService
        participant U as UploadService
    end
    box rgba(194,65,12,0.15) Storage
        participant R2 as R2 audio
        participant DB as SQLite
    end

    C->>PC: GET /playlists/{id}/play
    PC->>DB: check access, read track order
    PC-->>C: page of piece ids + cursor
    C->>MC: GET /music-pieces/{id}/stream
    MC->>PB: issuePlayToken
    MC->>U: signedAudioUrl
    MC-->>C: signed URL + play token
    C->>R2: GET audio
    C->>MC: POST /music-pieces/{id}/plays
    MC->>PB: recordPlay
    PB->>DB: insert play_events
```

`recordPlay` credits only seconds that fit after the token was issued, within the piece's length, and after the user's previous play ended.

## 5. Data model

Flyway migrations: `V1__baseline.sql`, `V2__Public_ids.java` (adds a random base62 `public_id` to users, playlists, artists, and music_pieces), `V3__playlist_members.sql`, `V4__notifications.sql`, `V5__user_play_preferences.sql`, `V6__tags.sql`, `V7__music_pieces_artist_index.sql`, `V8__play_events_millis.sql`, `V9__albums.sql`, `V10__user_roles.sql`, `V11__refresh_tokens.sql`, `V12__follows_visibility.sql`, `V13__follow_notifications.sql` (rebuilds `notifications` so `playlist_id` can be null for `NEW_FOLLOWER`), `V14__unmask_song_titles.sql` (puts back the 22 titles the profanity filter masked, one letter starred), `V15__track_numbers.sql`, `V16__listening_privacy.sql`.

### Core tables

```mermaid
erDiagram
    users ||--o| profile_details : has
    users ||--o| otp_codes : "pending code"
    users ||--o{ playlists : owns
    users ||--o{ music_pieces : uploads
    artists ||--o{ music_pieces : performs
    artists ||--o{ albums : has
    albums ||--o{ music_pieces : groups
    playlists ||--o{ playlist_tracks : contains
    music_pieces ||--o{ playlist_tracks : "in"
    playlists ||--o{ playlist_members : "shared with"
    users ||--o{ playlist_members : "member"
    users ||--o{ play_events : listens
    music_pieces ||--o{ play_events : played

    users {
        string user_id PK
        string public_id
        string username "unique, case-insensitive"
        string email
        string password_hash
        string onboarding_step
        string follows_visibility "EVERYONE, FRIENDS or NO_ONE"
    }
    playlists {
        string playlist_id PK
        string public_id
        string owner_id FK
        bool is_public
        string playlist_name
    }
    music_pieces {
        string music_piece_id PK
        string public_id
        string uploader_user_id FK
        string artist_id FK
        string mp3_file_url "R2 key"
        int duration_seconds
        bool is_public
        string album_id FK "null for a single"
        bool uses_album_cover "cover_url copies the album's"
    }
    albums {
        string album_id PK
        string public_id
        string artist_id FK
        string album_name "unique per artist, case-insensitive"
        string cover_url "shared with pieces that use it"
        string created_by_user_id FK
    }
    artists {
        string artist_id PK
        string public_id
        string artist_name "unique, case-insensitive"
        string created_by_user_id FK
    }
    playlist_tracks {
        string playlist_id PK
        string music_piece_id PK
        int playlist_position
    }
    playlist_members {
        string playlist_id PK
        string user_id PK
        string permission "LISTENER / EDITOR"
        string status "PENDING / ACCEPTED"
    }
    play_events {
        string play_event_id PK
        string user_id FK
        string music_piece_id FK
        string context_playlist_id FK
        int listen_duration_seconds
    }
```

`artists.created_by_user_id` points at `users`, and `play_events.context_playlist_id` at `playlists`; left out of the diagram to keep the lines readable.

### Social, favorites, and tags

All join tables, keyed by the pair of ids.

```mermaid
erDiagram
    users ||--o{ follows : "follows / followed by"
    users ||--o{ user_saved_playlists : saves
    playlists ||--o{ user_saved_playlists : ""
    users ||--o{ user_favorite_artists : favorites
    artists ||--o{ user_favorite_artists : ""
    users ||--o{ user_favorite_tracks : favorites
    music_pieces ||--o{ user_favorite_tracks : ""
    tags ||--o{ playlist_tags : ""
    playlists ||--o{ playlist_tags : ""
    tags ||--o{ music_piece_tags : ""
    music_pieces ||--o{ music_piece_tags : ""
```
