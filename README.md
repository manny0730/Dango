# Dango

An anime tracking client built with Kotlin and Jetpack Compose that lets users sign in to **MyAnimeList** and **AniList** from one interface.

## Planned Features
- Independent sign-in for MyAnimeList (OAuth2 PKCE) and AniList (Implicit Grant)
- Quick account switching for users who maintain lists on both platforms
- Offline-first local caching via Android Room
- Future two-way list syncing mapped via AniList's `idMal` field

## Local Setup (Credentials)
API Client IDs are never committed to this repository. Before building in Android Studio, add your own developer Client IDs to the gitignored `local.properties` file in the project root:

```properties
MAL_CLIENT_ID=your_mal_client_id
ANILIST_CLIENT_ID=your_anilist_client_id
```