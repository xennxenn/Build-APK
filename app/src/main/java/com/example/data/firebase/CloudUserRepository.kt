package com.example.data.firebase

import android.content.Context
import android.os.Build
import androidx.annotation.Keep
import com.example.R
import com.example.data.local.SiteProfileEntity
import com.example.data.local.WatchHistoryEntity
import com.google.firebase.FirebaseApp
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.Query
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

@Keep
@IgnoreExtraProperties
data class CloudUserProfile(
  @DocumentId val id: String = "",
  val userId: String = "",
  val email: String = "",
  val displayName: String = "",
  val photoUrl: String = "",
  val activeProfileId: String = "",
  val activeBaseUrl: String = "",
  val preferredAudioTrack: String = "",
  val adBlockEnabled: Boolean = true,
  val lastDeviceName: String = "",
  val createdAt: Timestamp? = null,
  val updatedAt: Timestamp? = null,
  val lastLoginAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class CloudWatchHistoryItem(
  @DocumentId val id: String = "",
  val userId: String = "",
  val movieUrl: String = "",
  val title: String = "",
  val thumbnailUrl: String = "",
  val backdropUrl: String = "",
  val categoryName: String = "",
  val quality: String = "HD",
  val audioTrack: String = "THAI_DUB",
  val episodeLabel: String = "",
  val sourceUrl: String = "",
  val positionMs: Long = 0L,
  val durationMs: Long = 0L,
  val favorite: Boolean = false,
  val liveTv: Boolean = false,
  val siteName: String = "",
  val watchedAt: Timestamp? = null,
  val createdAt: Timestamp? = null,
  val updatedAt: Timestamp? = null,
) {
  fun toLocalEntity(): WatchHistoryEntity =
    WatchHistoryEntity(
      movieUrl = movieUrl,
      title = title,
      thumbnailUrl = thumbnailUrl,
      backdropUrl = backdropUrl,
      categoryName = categoryName,
      quality = quality.ifBlank { "HD" },
      audioTrack = audioTrack.ifBlank { "THAI_DUB" },
      episodeLabel = episodeLabel,
      sourceUrl = sourceUrl,
      positionMs = positionMs.coerceAtLeast(0L),
      durationMs = durationMs.coerceAtLeast(0L),
      lastWatchedAt = (watchedAt ?: updatedAt)?.toDate()?.time ?: System.currentTimeMillis(),
      isFavorite = favorite,
    )
}

@Keep
@IgnoreExtraProperties
data class CloudCustomProfile(
  @DocumentId val id: String = "",
  val userId: String = "",
  val name: String = "",
  val baseUrl: String = "",
  val badgeLabel: String = "",
  val sortOrder: Int = 100,
  val createdAt: Timestamp? = null,
  val updatedAt: Timestamp? = null,
) {
  fun toSiteProfileEntity(): SiteProfileEntity =
    SiteProfileEntity(
      id = id,
      name = name,
      baseUrl = baseUrl,
      badgeLabel = badgeLabel.ifBlank { "กำหนดเอง" },
      isBuiltIn = false,
      sortOrder = sortOrder,
    )
}

class CloudUserRepository(appContext: Context) {
  private val db: FirebaseFirestore? =
    runCatching {
      if (FirebaseApp.getApps(appContext).isEmpty()) {
        FirebaseApp.initializeApp(appContext)
      }
      if (FirebaseApp.getApps(appContext).isEmpty()) {
        null
      } else {
        val dbIdRes =
          appContext.resources.getIdentifier("firestore_database_id", "string", appContext.packageName)
        val dbId = if (dbIdRes != 0) appContext.getString(dbIdRes).trim() else ""
        if (dbId.isNotEmpty()) FirebaseFirestore.getInstance(dbId) else FirebaseFirestore.getInstance()
      }
    }.getOrNull()

  val isAvailable: Boolean
    get() = db != null

  private fun deviceModelName(): String {
    val manufacturer = Build.MANUFACTURER.orEmpty().trim()
    val model = Build.MODEL.orEmpty().trim()
    val combined =
      when {
        model.startsWith(manufacturer, ignoreCase = true) -> model
        manufacturer.isNotBlank() && model.isNotBlank() -> "$manufacturer $model"
        model.isNotBlank() -> model
        else -> "Android Device"
      }
    return combined.take(120).ifBlank { "Android Device" }
  }

  private fun userDocRef(firestore: FirebaseFirestore, uid: String) =
    firestore.collection("users").document(uid)

  private fun historyCollection(firestore: FirebaseFirestore, uid: String) =
    userDocRef(firestore, uid).collection("watchHistory")

  private fun customProfilesCollection(firestore: FirebaseFirestore, uid: String) =
    userDocRef(firestore, uid).collection("customProfiles")

  fun historyDocIdForUrl(movieUrl: String): String {
    val bytes = MessageDigest.getInstance("SHA-256").digest(movieUrl.toByteArray(Charsets.UTF_8))
    return bytes.take(16).joinToString("") { "%02x".format(it) }
  }

  /**
   * Registers or refreshes the user's cloud profile on sign-in and returns their saved preferences
   * (including their last selected website profile across devices!).
   */
  suspend fun upsertUserOnSignIn(
    user: FirebaseUser,
    fallbackProfileId: String,
    fallbackBaseUrl: String,
  ): Result<CloudUserProfile> {
    val firestore = db ?: return Result.failure(IllegalStateException("Firebase not configured"))
    val uid = user.uid
    val path = "users/$uid"
    return try {
      val docRef = userDocRef(firestore, uid)
      val existingSnap = docRef.get().await()
      val email = user.email?.trim().orEmpty().ifBlank { "${uid}@users.local" }
      val displayName =
        user.displayName?.trim()?.take(120)?.takeIf { it.isNotBlank() }
          ?: email.substringBefore("@").take(120).ifBlank { "ผู้ใช้งาน DooTV" }
      val photoUrl = user.photoUrl?.toString()?.take(1024).orEmpty()
      val deviceName = deviceModelName()

      if (existingSnap.exists()) {
        val existing =
          existingSnap.toObject(CloudUserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        val updates =
          mapOf<String, Any>(
            "email" to email,
            "displayName" to displayName,
            "photoUrl" to photoUrl,
            "lastDeviceName" to deviceName,
            "updatedAt" to FieldValue.serverTimestamp(),
            "lastLoginAt" to FieldValue.serverTimestamp(),
          )
        docRef.update(updates).await()
        Result.success(
          (existing ?: CloudUserProfile(id = uid, userId = uid)).copy(
            email = email,
            displayName = displayName,
            photoUrl = photoUrl,
            lastDeviceName = deviceName,
            activeProfileId = existing?.activeProfileId?.ifBlank { fallbackProfileId } ?: fallbackProfileId,
            activeBaseUrl = existing?.activeBaseUrl?.ifBlank { fallbackBaseUrl } ?: fallbackBaseUrl,
          )
        )
      } else {
        val payload =
          mapOf<String, Any>(
            "userId" to uid,
            "email" to email,
            "displayName" to displayName,
            "photoUrl" to photoUrl,
            "activeProfileId" to fallbackProfileId.take(120),
            "activeBaseUrl" to fallbackBaseUrl.take(500),
            "preferredAudioTrack" to "THAI_DUB",
            "adBlockEnabled" to true,
            "lastDeviceName" to deviceName,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
            "lastLoginAt" to FieldValue.serverTimestamp(),
          )
        docRef.set(payload).await()
        Result.success(
          CloudUserProfile(
            id = uid,
            userId = uid,
            email = email,
            displayName = displayName,
            photoUrl = photoUrl,
            activeProfileId = fallbackProfileId,
            activeBaseUrl = fallbackBaseUrl,
            preferredAudioTrack = "THAI_DUB",
            adBlockEnabled = true,
            lastDeviceName = deviceName,
          )
        )
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      FirestoreErrorHandler.logAndFormat(e, FirestoreOperationType.WRITE, path)
      Result.failure(e)
    }
  }

  suspend fun saveActiveSiteProfile(uid: String, profileId: String, baseUrl: String): Result<Unit> {
    val firestore = db ?: return Result.success(Unit)
    val path = "users/$uid"
    return try {
      userDocRef(firestore, uid)
        .update(
          mapOf(
            "activeProfileId" to profileId.take(120),
            "activeBaseUrl" to baseUrl.take(500),
            "lastDeviceName" to deviceModelName(),
            "updatedAt" to FieldValue.serverTimestamp(),
            "lastLoginAt" to FieldValue.serverTimestamp(),
          )
        )
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      FirestoreErrorHandler.logAndFormat(e, FirestoreOperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun saveUserPreferences(
    uid: String,
    preferredAudioTrack: String,
    adBlockEnabled: Boolean,
  ): Result<Unit> {
    val firestore = db ?: return Result.success(Unit)
    val path = "users/$uid"
    return try {
      userDocRef(firestore, uid)
        .update(
          mapOf(
            "preferredAudioTrack" to preferredAudioTrack.take(32),
            "adBlockEnabled" to adBlockEnabled,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        )
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      FirestoreErrorHandler.logAndFormat(e, FirestoreOperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  fun observeUserProfile(uid: String): Flow<CloudUserProfile?> =
    callbackFlow {
      val firestore = db
      if (firestore == null) {
        awaitClose {}
        return@callbackFlow
      }
      val path = "users/$uid"
      val listener =
        userDocRef(firestore, uid).addSnapshotListener { snap, error ->
          if (error != null) {
            FirestoreErrorHandler.logAndFormat(error, FirestoreOperationType.GET, path)
            return@addSnapshotListener
          }
          val profile =
            snap?.toObject(CloudUserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
          trySend(profile)
        }
      awaitClose { listener.remove() }
    }

  fun observeWatchHistory(uid: String): Flow<List<CloudWatchHistoryItem>> =
    callbackFlow {
      val firestore = db
      if (firestore == null) {
        awaitClose {}
        return@callbackFlow
      }
      val path = "users/$uid/watchHistory"
      val listener =
        historyCollection(firestore, uid)
          .orderBy("watchedAt", Query.Direction.DESCENDING)
          .limit(100)
          .addSnapshotListener { snaps, error ->
            if (error != null) {
              FirestoreErrorHandler.logAndFormat(error, FirestoreOperationType.LIST, path)
              return@addSnapshotListener
            }
            val list =
              snaps?.documents?.mapNotNull { doc ->
                doc.toObject(
                  CloudWatchHistoryItem::class.java,
                  DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                )
              }.orEmpty()
            trySend(list)
          }
      awaitClose { listener.remove() }
    }

  suspend fun upsertWatchHistory(
    uid: String,
    entity: WatchHistoryEntity,
    siteName: String,
    liveTv: Boolean = false,
  ): Result<Unit> {
    val firestore = db ?: return Result.success(Unit)
    val docId = historyDocIdForUrl(entity.movieUrl)
    val path = "users/$uid/watchHistory/$docId"
    return try {
      val ref = historyCollection(firestore, uid).document(docId)
      val exists = ref.get().await().exists()
      val safeThumbnail = entity.thumbnailUrl.takeIf { it.startsWith("http", ignoreCase = true) }.orEmpty().take(1000)
      val safeBackdrop = entity.backdropUrl.takeIf { it.startsWith("http", ignoreCase = true) }.orEmpty().take(1000)
      val safeSource = entity.sourceUrl.takeIf { it.startsWith("http", ignoreCase = true) }.orEmpty().take(1000)
      val clampedPos = entity.positionMs.coerceIn(0L, 86_400_000L)
      val clampedDur = entity.durationMs.coerceIn(0L, 86_400_000L)

      if (exists) {
        ref
          .update(
            mapOf(
              "movieUrl" to entity.movieUrl.take(1000),
              "title" to entity.title.take(300).ifBlank { "ไม่ระบุชื่อเรื่อง" },
              "thumbnailUrl" to safeThumbnail,
              "backdropUrl" to safeBackdrop,
              "categoryName" to entity.categoryName.take(120),
              "quality" to entity.quality.take(64).ifBlank { "HD" },
              "audioTrack" to entity.audioTrack.take(32).ifBlank { "THAI_DUB" },
              "episodeLabel" to entity.episodeLabel.take(120),
              "sourceUrl" to safeSource,
              "positionMs" to clampedPos,
              "durationMs" to clampedDur,
              "favorite" to entity.isFavorite,
              "liveTv" to liveTv,
              "siteName" to siteName.take(120),
              "watchedAt" to FieldValue.serverTimestamp(),
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          )
          .await()
      } else {
        ref
          .set(
            mapOf(
              "userId" to uid,
              "movieUrl" to entity.movieUrl.take(1000),
              "title" to entity.title.take(300).ifBlank { "ไม่ระบุชื่อเรื่อง" },
              "thumbnailUrl" to safeThumbnail,
              "backdropUrl" to safeBackdrop,
              "categoryName" to entity.categoryName.take(120),
              "quality" to entity.quality.take(64).ifBlank { "HD" },
              "audioTrack" to entity.audioTrack.take(32).ifBlank { "THAI_DUB" },
              "episodeLabel" to entity.episodeLabel.take(120),
              "sourceUrl" to safeSource,
              "positionMs" to clampedPos,
              "durationMs" to clampedDur,
              "favorite" to entity.isFavorite,
              "liveTv" to liveTv,
              "siteName" to siteName.take(120),
              "watchedAt" to FieldValue.serverTimestamp(),
              "createdAt" to FieldValue.serverTimestamp(),
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          )
          .await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      FirestoreErrorHandler.logAndFormat(e, FirestoreOperationType.WRITE, path)
      Result.failure(e)
    }
  }

  suspend fun deleteWatchHistoryItem(uid: String, movieUrl: String): Result<Unit> {
    val firestore = db ?: return Result.success(Unit)
    val docId = historyDocIdForUrl(movieUrl)
    val path = "users/$uid/watchHistory/$docId"
    return try {
      historyCollection(firestore, uid).document(docId).delete().await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      FirestoreErrorHandler.logAndFormat(e, FirestoreOperationType.DELETE, path)
      Result.failure(e)
    }
  }

  suspend fun clearWatchHistory(uid: String): Result<Unit> {
    val firestore = db ?: return Result.success(Unit)
    val path = "users/$uid/watchHistory"
    return try {
      val docs = historyCollection(firestore, uid).get().await().documents
      docs.forEach { doc ->
        val isFav = doc.getBoolean("favorite") == true
        if (isFav) {
          doc.reference
            .update(
              mapOf(
                "positionMs" to 0L,
                "updatedAt" to FieldValue.serverTimestamp(),
              )
            )
            .await()
        } else {
          doc.reference.delete().await()
        }
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      FirestoreErrorHandler.logAndFormat(e, FirestoreOperationType.DELETE, path)
      Result.failure(e)
    }
  }

  fun observeCustomProfiles(uid: String): Flow<List<CloudCustomProfile>> =
    callbackFlow {
      val firestore = db
      if (firestore == null) {
        awaitClose {}
        return@callbackFlow
      }
      val path = "users/$uid/customProfiles"
      val listener =
        customProfilesCollection(firestore, uid)
          .orderBy("sortOrder", Query.Direction.ASCENDING)
          .addSnapshotListener { snaps, error ->
            if (error != null) {
              FirestoreErrorHandler.logAndFormat(error, FirestoreOperationType.LIST, path)
              return@addSnapshotListener
            }
            val list =
              snaps?.documents?.mapNotNull { doc ->
                doc.toObject(
                  CloudCustomProfile::class.java,
                  DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                )
              }.orEmpty()
            trySend(list)
          }
      awaitClose { listener.remove() }
    }

  suspend fun upsertCustomProfile(uid: String, profile: SiteProfileEntity): Result<Unit> {
    val firestore = db ?: return Result.success(Unit)
    val safeId = profile.id.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(120)
    val path = "users/$uid/customProfiles/$safeId"
    return try {
      val ref = customProfilesCollection(firestore, uid).document(safeId)
      val exists = ref.get().await().exists()
      if (exists) {
        ref
          .update(
            mapOf(
              "name" to profile.name.take(80),
              "baseUrl" to profile.baseUrl.take(500),
              "badgeLabel" to profile.badgeLabel.take(80),
              "sortOrder" to profile.sortOrder.coerceIn(0, 10000),
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          )
          .await()
      } else {
        ref
          .set(
            mapOf(
              "userId" to uid,
              "name" to profile.name.take(80),
              "baseUrl" to profile.baseUrl.take(500),
              "badgeLabel" to profile.badgeLabel.take(80),
              "sortOrder" to profile.sortOrder.coerceIn(0, 10000),
              "createdAt" to FieldValue.serverTimestamp(),
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          )
          .await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      FirestoreErrorHandler.logAndFormat(e, FirestoreOperationType.WRITE, path)
      Result.failure(e)
    }
  }

  suspend fun deleteCustomProfile(uid: String, profileId: String): Result<Unit> {
    val firestore = db ?: return Result.success(Unit)
    val safeId = profileId.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(120)
    val path = "users/$uid/customProfiles/$safeId"
    return try {
      customProfilesCollection(firestore, uid).document(safeId).delete().await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      FirestoreErrorHandler.logAndFormat(e, FirestoreOperationType.DELETE, path)
      Result.failure(e)
    }
  }

  // =========================================================================
  // Admin-Only Analytics Queries (Strictly enforced by Firestore Rules too)
  // =========================================================================

  fun observeAllUsersForAdmin(): Flow<Result<List<CloudUserProfile>>> =
    callbackFlow {
      val firestore = db
      if (firestore == null) {
        trySend(Result.failure(IllegalStateException("Firebase not configured")))
        awaitClose {}
        return@callbackFlow
      }
      val path = "users"
      val listener =
        firestore.collection("users")
          .orderBy("lastLoginAt", Query.Direction.DESCENDING)
          .limit(200)
          .addSnapshotListener { snaps, error ->
            if (error != null) {
              val msg = FirestoreErrorHandler.logAndFormat(error, FirestoreOperationType.LIST, path)
              trySend(Result.failure(IllegalStateException(msg, error)))
              return@addSnapshotListener
            }
            val list =
              snaps?.documents?.mapNotNull { doc ->
                doc.toObject(
                  CloudUserProfile::class.java,
                  DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                )
              }.orEmpty()
            trySend(Result.success(list))
          }
      awaitClose { listener.remove() }
    }

  suspend fun fetchUserWatchHistoryForAdmin(targetUserId: String): Result<List<CloudWatchHistoryItem>> {
    val firestore = db ?: return Result.failure(IllegalStateException("Firebase not configured"))
    val path = "users/$targetUserId/watchHistory"
    return try {
      val snaps =
        historyCollection(firestore, targetUserId)
          .orderBy("watchedAt", Query.Direction.DESCENDING)
          .limit(100)
          .get()
          .await()
      val items =
        snaps.documents.mapNotNull { doc ->
          doc.toObject(
            CloudWatchHistoryItem::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
          )
        }
      Result.success(items)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      val msg = FirestoreErrorHandler.logAndFormat(e, FirestoreOperationType.LIST, path)
      Result.failure(IllegalStateException(msg, e))
    }
  }
}
