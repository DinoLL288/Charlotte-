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
import retrofit2.http.POST
import retrofit2.http.Query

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

    @POST("api/google-auth")
    suspend fun googleToken(@Body body: Map<String, String>): GoogleTokenResponse

    @GET("api/google-auth")
    suspend fun googleAuthStatus(): Map<String, kotlinx.serialization.json.JsonElement>
}

interface GooglePhotosApi {
    @GET("v1/mediaItems:batchGet")
    suspend fun batchGet(
        @Query("mediaItemIds") mediaItemIds: List<String>,
    ): GoogleBatchGetResponse
}

fun createCharlotteApi(sessionStore: SessionStore): CharlotteApi {
    val client = OkHttpClient.Builder()
        .addInterceptor(AuthInterceptor(sessionStore))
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
