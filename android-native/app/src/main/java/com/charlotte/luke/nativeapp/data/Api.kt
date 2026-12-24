package com.charlotte.luke.nativeapp.data

import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Response
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

const val SITE_BASE_URL = "https://charlotte-3ts.pages.dev/"
const val ORIGIN_HEADER = "https://charlotte-3ts.pages.dev"

val siteJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
}

/** Adds the Origin header every POST needs, plus the gallery session cookie. */
class AuthInterceptor(private val sessionStore: SessionStore) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val token = sessionStore.gallerySession
        val request = chain.request().newBuilder()
            .header("Origin", ORIGIN_HEADER)
            .apply { if (!token.isNullOrBlank()) header("Cookie", "gallery_session=$token") }
            .build()
        return chain.proceed(request)
    }
}

interface CharlotteApi {
    @POST("api/auth/login")
    suspend fun login(@Body body: Map<String, String>): retrofit2.Response<LoginResponse>

    @GET("api/auth/session")
    suspend fun session(): SessionResponse

    @GET("api/calendar")
    suspend fun calendar(): CalendarResponse

    @POST("api/calendar")
    suspend fun calendarAction(@Body body: kotlinx.serialization.json.JsonObject): CalendarActionResponse

    // Batch F2: the private .ics feed link (functions/api/calendar-sync.js).
    // POST {action: "get"|"rotate"} answers {ok, url, webcalUrl}.
    @POST("api/calendar-sync")
    suspend fun calendarSyncAction(@Body body: kotlinx.serialization.json.JsonObject): CalendarFeedLinkResponse

    @GET("api/plant")
    suspend fun plant(): PlantResponse

    @POST("api/plant")
    suspend fun plantAction(@Body body: Map<String, String>): PlantResponse

    @GET("api/question-room")
    suspend fun moodEntries(
        @Query("view") view: String = "mood",
        @Query("user") user: String,
    ): kotlinx.serialization.json.JsonObject

    @POST("api/question-room")
    suspend fun moodAction(@Body body: kotlinx.serialization.json.JsonObject): kotlinx.serialization.json.JsonObject

    @GET("api/custom-moods")
    suspend fun customMoods(): CustomMoodsResponse

    @POST("api/custom-moods")
    suspend fun customMoodAction(@Body body: kotlinx.serialization.json.JsonObject): CustomMoodsResponse

    @GET("api/trackers")
    suspend fun trackers(): TrackersResponse

    @GET("api/gallery")
    suspend fun gallery(): GalleryResponse

    @POST("api/gallery")
    suspend fun galleryAction(@Body body: kotlinx.serialization.json.JsonObject): kotlinx.serialization.json.JsonObject

    @GET("api/watch-together")
    suspend fun watchQueue(): WatchQueueResponse

    @POST("api/watch-together")
    suspend fun watchAction(@Body body: kotlinx.serialization.json.JsonObject): WatchQueueResponse

    @GET("api/youtube-videos")
    suspend fun youtubeVideos(): YoutubeVideosResponse

    // Video upload: after YouTube accepts the file, the site verifies
    // the video is unlisted and saves it to our shelf
    // (functions/api/youtube-videos.js). The body carries the videoId,
    // the access token that uploaded it, and the album.
    @POST("api/youtube-videos")
    suspend fun registerYoutubeVideo(@Body body: kotlinx.serialization.json.JsonObject): kotlinx.serialization.json.JsonObject

    @POST("api/google-auth")
    suspend fun googleToken(@Body body: Map<String, String>): GoogleTokenResponse

    @GET("api/google-auth")
    suspend fun googleAuthStatus(): Map<String, kotlinx.serialization.json.JsonElement>

    // --- Batch B: journal, wishlist, bucket list, timeline, profile ---

    @GET("api/journal")
    suspend fun journal(): JournalResponse

    @POST("api/journal")
    suspend fun journalAction(@Body body: kotlinx.serialization.json.JsonObject): JournalResponse

    @GET("api/wishlist")
    suspend fun wishlist(): WishlistResponse

    @POST("api/wishlist")
    suspend fun wishlistAction(@Body body: kotlinx.serialization.json.JsonObject): WishlistResponse

    @GET("api/bucket-list")
    suspend fun bucketList(): BucketListResponse

    @POST("api/bucket-list")
    suspend fun bucketListAction(@Body body: kotlinx.serialization.json.JsonObject): BucketListResponse

    @GET("api/timeline")
    suspend fun timeline(): TimelineResponse

    @POST("api/timeline")
    suspend fun timelineAction(@Body body: kotlinx.serialization.json.JsonObject): TimelineActionResponse

    @GET("api/profile")
    suspend fun profile(@Query("user") user: String): ProfileResponse

    @Multipart
    @POST("api/profile")
    suspend fun uploadAvatar(
        @Part("user") user: okhttp3.RequestBody,
        @Part avatar: okhttp3.MultipartBody.Part,
    ): ProfileResponse

    @GET("api/question-room")
    suspend fun preferences(
        @Query("view") view: String = "preferences",
        @Query("user") user: String,
    ): Preferences

    @POST("api/question-room")
    suspend fun preferencesAction(@Body body: kotlinx.serialization.json.JsonObject): PreferencesResponse

    @GET("api/shared-accounts")
    suspend fun sharedAccounts(): SharedAccountsResponse

    @POST("api/shared-accounts")
    suspend fun sharedAccountsAction(@Body body: kotlinx.serialization.json.JsonObject): SharedAccountsResponse

    @GET("api/youtube-config")
    suspend fun youtubeConfig(): YoutubeConfigResponse

    @POST("api/youtube-config")
    suspend fun youtubeConfigAction(@Body body: kotlinx.serialization.json.JsonObject): YoutubeConfigResponse

    @POST("api/auth/logout")
    suspend fun logout(): retrofit2.Response<kotlinx.serialization.json.JsonObject>

    // --- Batch C: would-you-rather, open-when, notes, apart, vault ---

    @GET("api/would-you-rather")
    suspend fun wouldYouRather(): WouldYouRatherResponse

    @POST("api/would-you-rather")
    suspend fun wouldYouRatherAction(@Body body: kotlinx.serialization.json.JsonObject): WouldYouRatherResponse

    @GET("api/open-when")
    suspend fun openWhen(): OpenWhenResponse

    @POST("api/open-when")
    suspend fun openWhenAction(@Body body: kotlinx.serialization.json.JsonObject): OpenWhenResponse

    @GET("api/notes")
    suspend fun notes(): NotesResponse

    @POST("api/notes")
    suspend fun notesAction(@Body body: kotlinx.serialization.json.JsonObject): NoteActionResponse

    @GET("api/apart")
    suspend fun apart(): ApartResponse

    @POST("api/apart")
    suspend fun apartAction(@Body body: kotlinx.serialization.json.JsonObject): ApartResponse

    @GET("api/vault")
    suspend fun vault(): VaultResponse

    @POST("api/vault")
    suspend fun vaultAction(@Body body: kotlinx.serialization.json.JsonObject): VaultResponse

    // --- Batch C: question-room views (question-room-worker/index.js) ---

    @GET("api/question-room")
    suspend fun playfulState(
        @Query("view") view: String = "playful-state",
    ): PlayfulStateResponse

    @POST("api/question-room")
    suspend fun questionRoomPost(@Body body: kotlinx.serialization.json.JsonObject): kotlinx.serialization.json.JsonObject

    @GET("api/question-room")
    suspend fun discoveries(
        @Query("view") view: String = "discoveries",
        @Query("user") user: String,
    ): DiscoveriesResponse

    // --- Batch E (parity): two truths & a lie (two-truths.html) ---
    // GET ?view=two-truths&user=... → the public state (the other
    // person's unguessed lie blanked to null). POSTs go through
    // questionRoomPost like the other games.

    @GET("api/question-room")
    suspend fun twoTruthsState(
        @Query("view") view: String = "two-truths",
        @Query("user") user: String,
    ): TwoTruthsState

    // --- Batch E: love store (love-store.html) ---

    @GET("api/question-room")
    suspend fun loveTasks(
        @Query("view") view: String = "love-tasks",
    ): LoveTasksResponse

    @GET("api/kiss-permission")
    suspend fun kissPermission(@Query("user") user: String): KissPermissionResponse

    @POST("api/kiss-permission")
    suspend fun kissPermissionAction(@Body body: kotlinx.serialization.json.JsonObject): KissPermissionResponse

    // --- Batch E: TikTok plans (functions/api/tiktok.js) ---

    @GET("api/tiktok")
    suspend fun tiktokPlans(): TikTokPlansResponse

    @POST("api/tiktok")
    suspend fun tiktokAction(@Body body: kotlinx.serialization.json.JsonObject): TikTokPlansResponse

    // --- Batch E: stickers (question-room-worker ?view=stickers) ---

    @GET("api/question-room")
    suspend fun stickerState(
        @Query("view") view: String = "stickers",
        @Query("user") user: String,
    ): StickerStateResponse

    // --- Batch E: photo stickers (functions/api/sticker-photo.js) ---
    // Same-origin proxy that reads a gallery photo server-side (the
    // photo hosts send no CORS headers) and returns the image bytes.

    @POST("api/sticker-photo")
    suspend fun stickerPhoto(@Body body: Map<String, String>): retrofit2.Response<okhttp3.ResponseBody>

    // --- Batch E: rules & boundaries (functions/api/rules.js) ---

    @GET("api/rules")
    suspend fun rules(): RulesResponse

    @POST("api/rules")
    suspend fun rulesAction(@Body body: kotlinx.serialization.json.JsonObject): RulesResponse

    @GET("api/question-room")
    suspend fun bathroom(
        @Query("view") view: String = "bathroom",
    ): BathroomResponse

    @GET("api/question-room")
    suspend fun questionNightMeta(
        @Query("view") view: String = "meta",
        @Query("user") user: String,
    ): QuestionNightMeta

    @GET("api/question-room")
    suspend fun questionNightHistory(
        @Query("view") view: String = "history",
    ): QuestionNightHistoryResponse

    @GET("api/question-room")
    suspend fun questionNightQuestions(
        @Query("view") view: String = "questions",
        @Query("sessionDate") sessionDate: String,
    ): QuestionNightQuestionsResponse

    // --- Batch D: shared whiteboard (functions/api/whiteboard.js) ---

    @GET("api/whiteboard")
    suspend fun whiteboard(): WhiteboardResponse

    @POST("api/whiteboard")
    suspend fun whiteboardAction(@Body body: kotlinx.serialization.json.JsonObject): kotlinx.serialization.json.JsonObject

    // --- Batch A (parity): site-wide notifications (functions/api/notifications.js) ---
    // GET ?user=Luke|Charlotte → {items, unread, sha} newest first.
    // POST actions: create {kind, from, to, title, body, link}, read
    // {id, user}, read-all {user}, remove {id, user}.

    @GET("api/notifications")
    suspend fun notifications(@Query("user") user: String): NotificationsResponse

    @POST("api/notifications")
    suspend fun notificationAction(@Body body: kotlinx.serialization.json.JsonObject): NotificationActionResponse

    // --- Batch A (parity): send a hug (functions/api/hugs.js) ---
    // GET → {totalHugs, log, sha}. POST {action: "hug", user} → same.

    @GET("api/hugs")
    suspend fun hugs(): HugsResponse

    @POST("api/hugs")
    suspend fun hugAction(@Body body: kotlinx.serialization.json.JsonObject): HugsResponse

    // --- Batch C (parity): wish upon a star (functions/api/wishes.js) ---
    // GET → {items, sha}. POST actions: add {text, addedBy} → {ok, sha,
    // items, id, item}; grant {id, grantedBy} → {ok, sha, items, id,
    // granted, grantedAt, grantedBy}; ungrant {id} → {ok, sha, items, id,
    // granted:false}; remove {id} → {ok, sha, items, id}. Unknown id →
    // 404, unknown action → 400. Response<> so the plain server error
    // ("Wish not found") survives instead of a bare HTTP status.

    @GET("api/wishes")
    suspend fun wishes(): retrofit2.Response<WishesResponse>

    @POST("api/wishes")
    suspend fun wishAction(@Body body: kotlinx.serialization.json.JsonObject): retrofit2.Response<WishActionResponse>

    // --- Sweet dreams (functions/api/sweet-dreams.js) ---
    // GET → {dreams, sha}. POST add {text, feeling, by} → {ok, sha,
    // dreams, id, dream}; remove {id, by} → {ok, sha, dreams, id}.
    // Response<> so the plain server error ("Only the person who
    // dreamt it can remove it", ...) survives instead of a bare
    // HTTP status — same reason as wishes.

    @GET("api/sweet-dreams")
    suspend fun sweetDreams(): retrofit2.Response<SweetDreamsResponse>

    @POST("api/sweet-dreams")
    suspend fun sweetDreamAction(@Body body: kotlinx.serialization.json.JsonObject): retrofit2.Response<SweetDreamActionResponse>

    // --- Date bingo (functions/api/date-bingo.js) ---
    // GET → {card, claimed, cardsPlayed, sha}. POST tick / untick
    // {index, by, cardsPlayed} and new-card {by, cardsPlayed} →
    // {ok, cardsPlayed, sha, card, claimed, newLines}.

    @GET("api/date-bingo")
    suspend fun dateBingo(): retrofit2.Response<DateBingoResponse>

    @POST("api/date-bingo")
    suspend fun dateBingoAction(@Body body: kotlinx.serialization.json.JsonObject): retrofit2.Response<DateBingoActionResponse>

    // --- Photo hunt (functions/api/photo-hunt.js) ---
    // GET → {missions, doneCount, allDone, sha}. POST tick / untick
    // {id, by} → {ok, sha, missions, allDone}.

    @GET("api/photo-hunt")
    suspend fun photoHunt(): retrofit2.Response<PhotoHuntResponse>

    @POST("api/photo-hunt")
    suspend fun photoHuntAction(@Body body: kotlinx.serialization.json.JsonObject): retrofit2.Response<PhotoHuntActionResponse>

    // --- Love coupons (functions/api/love-coupons.js) ---
    // GET → {coupons, activeCount, redeemedCount, sha}. POST add
    // {from, title, note, emoji} / redeem {by, id} / remove {by, id}
    // → {ok, sha, coupons}.

    @GET("api/love-coupons")
    suspend fun loveCoupons(): retrofit2.Response<LoveCouponsResponse>

    @POST("api/love-coupons")
    suspend fun loveCouponAction(@Body body: kotlinx.serialization.json.JsonObject): retrofit2.Response<LoveCouponActionResponse>
}

interface GooglePhotosApi {
    @GET("v1/mediaItems:batchGet")
    suspend fun batchGet(
        @Query("mediaItemIds") mediaItemIds: List<String>,
    ): GoogleBatchGetResponse
}

fun createCharlotteApi(sessionStore: SessionStore): CharlotteApi {
    // Generous timeouts: the 10-second defaults cut off avatar,
    // gallery and sticker uploads on a slow connection.
    val client = OkHttpClient.Builder()
        .addInterceptor(AuthInterceptor(sessionStore))
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()
    return Retrofit.Builder()
        .baseUrl(SITE_BASE_URL)
        .client(client)
        .addConverterFactory(siteJson.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(CharlotteApi::class.java)
}

fun createGooglePhotosApi(accessToken: String): GooglePhotosApi {
    val client = OkHttpClient.Builder()
        .addInterceptor { chain ->
            chain.proceed(
                chain.request().newBuilder()
                    .header("Authorization", "Bearer $accessToken")
                    .build()
            )
        }
        .build()
    return Retrofit.Builder()
        .baseUrl("https://photoslibrary.googleapis.com/")
        .client(client)
        .addConverterFactory(siteJson.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(GooglePhotosApi::class.java)
}
