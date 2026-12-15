package com.example.data

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.CancellationSignal
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CredentialManagerCallback
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetCredentialResponse
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import androidx.credentials.playservices.CredentialProviderPlayServicesImpl
import com.example.R
import com.example.model.AdminRole
import com.example.model.AppAdsAndSettingsConfig
import com.example.model.DramaCategory
import com.example.model.Episode
import com.example.model.ManagedUser
import com.example.model.ReelComment
import com.example.model.RewardClaimRecord
import com.example.model.RewardClaimTransitionOutcome
import com.example.model.RewardClaimType
import com.example.model.RewardWalletState
import com.example.model.SeriesRightsConfig
import com.example.model.ShortSeries
import com.example.model.SubscriptionPlanConfig
import com.example.model.SubtitleCue
import com.example.model.WatchProgress
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.example.model.DailyCheckInCallableOutcome
import com.example.model.DailyCheckInCallableStatus
import com.example.model.EpisodeLockMetadataStatus
import com.example.model.EpisodeUnlockCallableOutcome
import com.example.model.EpisodeUnlockCallableStatus
import com.example.model.MissionRewardCallableOutcome
import com.example.model.RewardFeatureConfigState
import com.example.model.VerifiedEpisodeUnlockReceipt
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import java.security.MessageDigest
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

enum class OperationType {
    GET, LIST, CREATE, UPDATE, DELETE
}

data class FirebaseConnectionStatus(
    val isSdkInitialized: Boolean = false,
    val projectId: String = "",
    val applicationId: String = "",
    val databaseId: String = "(default)",
    val hasOAuthWebClient: Boolean = false,
    val authenticatedUid: String? = null,
    val authenticatedEmail: String? = null,
    val lastCloudSyncNote: String = "تم تهيئة حزمة Firebase Auth & Firestore محلياً"
)

data class AdminVerificationResult(
    val isVerifiedAdmin: Boolean = false,
    val isPrimaryOwner: Boolean = false,
    val role: AdminRole = AdminRole.NONE,
    val uid: String? = null,
    val email: String? = null,
    val reason: String = "لم يتم التحقق من صلاحية المالك عبر Firebase بعد"
)

data class PublicAppStatusSnapshot(
    val maintenanceMode: Boolean = false,
    val forceUpdateRequired: Boolean = false,
    val minSupportedVersion: String = "1.0.0",
    val announcementBanner: String = "مرحباً بكم في Drama Plus — شاهد أحدث المسلسلات القصيرة بجودة سينمائية",
    val catalogUpdatedAtEpochMs: Long? = null,
    val updatedAtEpochMs: Long = 0L,
    val updatedByUid: String? = null,
    val documentExists: Boolean = false
)

data class AdminSettingsSnapshot(
    val subscriptionConfig: SubscriptionPlanConfig = SubscriptionPlanConfig(),
    val adsEnabled: Boolean = true,
    val bannerAdsEnabled: Boolean = true,
    val preRollVideoAdsEnabled: Boolean = true,
    val interstitialFrequencyEpisodes: Int = 3,
    val adNetworkProviderLabel: String = "DramaPlus AdServer",
    val updatedAtEpochMs: Long = 0L,
    val updatedByUid: String? = null,
    val documentExists: Boolean = false
)

data class AppConfigSyncResult(
    val publicStatusResult: Result<PublicAppStatusSnapshot?>,
    val adminSettingsResult: Result<AdminSettingsSnapshot?>?,
    val isAdminSettingsAuthorized: Boolean
)

data class RawFirestoreEpisodeRecord(
    val id: String,
    val seriesId: String,
    val fields: Map<String, Any?>
)

data class RawFirestoreSeriesRecord(
    val id: String,
    val fields: Map<String, Any?>,
    val episodes: List<RawFirestoreEpisodeRecord> = emptyList()
)

data class CatalogSyncResult(
    val series: List<ShortSeries>,
    val isSuccess: Boolean,
    val errorMessage: String? = null,
    val adminSeries: List<ShortSeries> = emptyList()
)

/**
 * Manages real Firebase Authentication, Cloud Firestore operations, and zero-trust Admin RBAC
 * verification for the `drama-plus66` Firebase project.
 *
 * Security invariants:
 * - Never grants Admin role automatically to any user.
 * - Verifies Admin/Owner status strictly by reading `/admins/{uid}` from Cloud Firestore for an
 *   authenticated `FirebaseAuth` user (`enabled == true && role in ['owner', 'admin']`).
 * - Blocks all Admin write/delete operations when the caller is not a Firebase-verified Admin.
 */
class FirebaseCloudManager(
    private val appContext: Context?,
    private val overrideAuth: FirebaseAuth? = null,
    private val overrideFirestore: FirebaseFirestore? = null,
    private val overrideFunctions: FirebaseFunctions? = null
) {

    val status: FirebaseConnectionStatus by lazy { inspectConfiguration() }

    @Volatile
    private var cachedAdminVerification: AdminVerificationResult = AdminVerificationResult()

    @Volatile
    private var cachedAdminVerificationEpoch: Long = 0L

    @Volatile
    private var cachedServerOwnerGuardDoc: Map<String, Any?>? = null

    @Volatile
    private var cachedServerOwnerGuardUid: String? = null

    @Volatile
    private var cachedServerManagedUserDoc: Map<String, Any?>? = null

    @Volatile
    private var cachedServerManagedUserUid: String? = null

    @Volatile
    private var lastAdminSeriesCatalog: List<ShortSeries> = emptyList()

    private val verificationEpoch = java.util.concurrent.atomic.AtomicLong(1L)
    private val observerSessionSeq = java.util.concurrent.atomic.AtomicLong(0L)
    private val adminVerificationStateLock = Any()

    @Volatile
    private var lastKnownActiveAuthUid: String? = null

    @Volatile
    private var activeObserverSessionToken: Long = 0L

    @Volatile
    private var adminDocListenerRegistration: com.google.firebase.firestore.ListenerRegistration? = null

    @Volatile
    private var ownerGuardListenerRegistration: com.google.firebase.firestore.ListenerRegistration? = null

    @Volatile
    private var managedUserListenerRegistration: com.google.firebase.firestore.ListenerRegistration? = null

    @Volatile
    private var authStateListener: FirebaseAuth.AuthStateListener? = null

    private val registeredAuthStateListenersCounter = java.util.concurrent.atomic.AtomicInteger(0)

    @Volatile
    var simulatedAdminVerificationDelayMsForTest: Long = 0L

    @Volatile
    var simulatedOwnerGuardReadFailureForTest: Exception? = null

    @Volatile
    var simulatedManagedUserWriteFailureForTest: Exception? = null

    private val lastSyncedPositionMsByEpisode = java.util.concurrent.ConcurrentHashMap<String, Int>()
    private val lastSyncedWallClockMsByEpisode = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val cloudWatchSyncWritesCounter = java.util.concurrent.atomic.AtomicInteger(0)
    private val lastFetchSubcollectionQueriesCounter = java.util.concurrent.atomic.AtomicInteger(0)
    private val callableIdTokenForceRefreshCounter = java.util.concurrent.atomic.AtomicInteger(0)

    @Volatile
    var customCallableTokenForceRefreshHookForTest: (suspend (uid: String) -> Boolean)? = null

    fun getCallableIdTokenForceRefreshCountForTest(): Int = callableIdTokenForceRefreshCounter.get()

    fun resetCallableIdTokenForceRefreshCountForTest() {
        callableIdTokenForceRefreshCounter.set(0)
    }

    fun hasFirebaseAuthRuntime(): Boolean = authOrNull != null

    /**
     * Optional test hook for simulating a successful `collectionGroup("episodes")` query
     * or verifying zero N+1 subcollection queries when `collectionGroup` succeeds.
     */
    @Volatile
    var customCollectionGroupEpisodeDocsProvider: (suspend (FirebaseFirestore) -> List<com.google.firebase.firestore.DocumentSnapshot>)? = null

    /**
     * Optional hooks for deterministic JVM/Robolectric verification of Q1, Q3, and Admin catalog flows.
     */
    @Volatile
    var customPublicQ1RecordsProvider: (suspend (Long) -> List<RawFirestoreSeriesRecord>)? = null

    @Volatile
    var customSeriesEpisodesQ3RecordsProvider: (suspend (String) -> List<RawFirestoreEpisodeRecord>)? = null

    @Volatile
    var customAdminSeriesRecordsProvider: (suspend () -> List<RawFirestoreSeriesRecord>)? = null

    @Volatile
    var simulatedPublicQ1ExceptionForTest: Exception? = null

    @Volatile
    var customPosterImageUploadHandler: (suspend (localImageUri: String, seriesIdHint: String) -> Result<String>)? = null

    @Volatile
    private var _simulatedActiveAuthUid: String? = null

    var simulatedActiveAuthUid: String?
        get() = _simulatedActiveAuthUid
        set(value) {
            val normalized = value?.trim()?.takeIf { it.isNotEmpty() }
            synchronized(adminVerificationStateLock) {
                val previous = _simulatedActiveAuthUid
                _simulatedActiveAuthUid = value
                if (previous != normalized) {
                    verificationEpoch.incrementAndGet()
                    lastKnownActiveAuthUid = authOrNull?.currentUser?.uid?.trim()?.takeIf { it.isNotEmpty() } ?: normalized
                    lastAdminSeriesCatalog = emptyList()
                    cachedServerOwnerGuardDoc = null
                    cachedServerOwnerGuardUid = null
                    cachedServerManagedUserDoc = null
                    cachedServerManagedUserUid = null
                    cachedAdminVerificationEpoch = 0L
                }
            }
        }

    @Volatile
    var simulatedServerNowEpochMsOverride: Long? = null

    fun getVerificationEpoch(): Long = verificationEpoch.get()

    fun getCurrentVerificationEpoch(): Long = verificationEpoch.get()

    fun bumpVerificationEpoch(): Long = verificationEpoch.incrementAndGet()

    fun getActiveAuthStateListenersCount(): Int = registeredAuthStateListenersCounter.get()

    fun hasActiveAuthStateListener(): Boolean =
        synchronized(adminVerificationStateLock) {
            activeObserverSessionToken != 0L && (authStateListener != null || authOrNull == null)
        }

    fun hasActiveRoleSnapshotListeners(): Boolean =
        synchronized(adminVerificationStateLock) {
            adminDocListenerRegistration != null ||
                ownerGuardListenerRegistration != null ||
                managedUserListenerRegistration != null
        }

    fun getActiveObserverSessionToken(): Long = activeObserverSessionToken

    fun getCloudWatchSyncWritesCount(): Int = cloudWatchSyncWritesCounter.get()

    fun getLastFetchSubcollectionQueriesCount(): Int = lastFetchSubcollectionQueriesCounter.get()

    private fun resolveActiveAuthUid(): String? =
        authOrNull?.currentUser?.uid?.trim()?.takeIf { it.isNotEmpty() }
            ?: _simulatedActiveAuthUid?.trim()?.takeIf { it.isNotEmpty() }

    @Volatile
    private var rebindActiveFirestoreRoleListenersCallback: (() -> Unit)? = null

    private fun removeFirestoreRoleListenersLocked(keepRebindCallback: Boolean = false) {
        if (!keepRebindCallback) {
            rebindActiveFirestoreRoleListenersCallback = null
        }
        adminDocListenerRegistration?.let { runCatching { it.remove() } }
        adminDocListenerRegistration = null
        ownerGuardListenerRegistration?.let { runCatching { it.remove() } }
        ownerGuardListenerRegistration = null
        managedUserListenerRegistration?.let { runCatching { it.remove() } }
        managedUserListenerRegistration = null
    }

    /**
     * Explicitly removes the active `AuthStateListener` and all coordinated Firestore role/guard/suspension
     * `SnapshotListener` registrations. If [sessionToken] is provided, only removes the listeners if the
     * caller's session token still matches [activeObserverSessionToken] so tearing down an old ViewModel
     * never detaches a newer ViewModel's listeners.
     */
    fun stopObservingAdminRoleChanges(sessionToken: Long? = null) {
        synchronized(adminVerificationStateLock) {
            if (sessionToken != null && sessionToken != activeObserverSessionToken) {
                return
            }
            activeObserverSessionToken = 0L
            removeFirestoreRoleListenersLocked()
            val existingAuthListener = authStateListener
            authStateListener = null
            if (existingAuthListener != null) {
                runCatching { authOrNull?.removeAuthStateListener(existingAuthListener) }
                registeredAuthStateListenersCounter.updateAndGet { count -> (count - 1).coerceAtLeast(0) }
            }
        }
    }

    fun clearCachedAdminData() {
        synchronized(adminVerificationStateLock) {
            val activeUid = resolveActiveAuthUid()
            val currentEpoch = verificationEpoch.get()
            val cached = cachedAdminVerification
            val cachedUid = cached.uid?.trim()?.takeIf { it.isNotEmpty() }

            val isFreshNonAdminRejectionForCurrentSession =
                activeUid != null &&
                    currentEpoch > 0L &&
                    lastKnownActiveAuthUid == activeUid &&
                    cachedUid == activeUid &&
                    cachedAdminVerificationEpoch == currentEpoch &&
                    !cached.isVerifiedAdmin &&
                    !cached.isPrimaryOwner &&
                    !cached.role.hasAdminDashboardAccess

            lastAdminSeriesCatalog = emptyList()
            cachedServerOwnerGuardDoc = null
            cachedServerOwnerGuardUid = null

            if (isFreshNonAdminRejectionForCurrentSession) {
                if (cachedServerManagedUserUid != activeUid) {
                    cachedServerManagedUserDoc = null
                    cachedServerManagedUserUid = null
                }
                return
            }

            verificationEpoch.incrementAndGet()
            cachedServerManagedUserDoc = null
            cachedServerManagedUserUid = null
            cachedAdminVerificationEpoch = 0L
            cachedAdminVerification = AdminVerificationResult(
                isVerifiedAdmin = false,
                isPrimaryOwner = false,
                role = AdminRole.NONE,
                uid = activeUid,
                email = null,
                reason = "تم مسح حالة التحقق الإداري المخزنة مؤقتاً"
            )
        }
    }

    /**
     * Returns the separated Admin catalog snapshot (containing drafts, withdrawn, and expired series)
     * strictly when the current caller is a verified Admin/Owner whose active UID matches the verified UID.
     * Immediately purges and returns `emptyList()` on any UID mismatch, sign-out, or role revocation.
     */
    fun getAdminSeriesCatalog(): List<ShortSeries> {
        val verified = getCachedAdminVerification()
        if (!verified.isVerifiedAdmin || verified.uid.isNullOrBlank()) {
            lastAdminSeriesCatalog = emptyList()
            return emptyList()
        }
        return lastAdminSeriesCatalog
    }

    private val authOrNull: FirebaseAuth?
        get() {
            if (overrideAuth != null) return overrideAuth
            return try {
                if (ensureFirebaseInitialized()) Firebase.auth else null
            } catch (_: Throwable) {
                null
            }
        }

    private val firestoreOrNull: FirebaseFirestore?
        get() {
            if (overrideFirestore != null) return overrideFirestore
            val ctx = appContext ?: return null
            if (!ensureFirebaseInitialized()) return null
            return try {
                val dbId = ctx.getString(R.string.firestore_database_id).trim()
                if (dbId.isEmpty() || dbId == "(default)") {
                    FirebaseFirestore.getInstance()
                } else {
                    FirebaseFirestore.getInstance(dbId)
                }
            } catch (_: Throwable) {
                try {
                    FirebaseFirestore.getInstance()
                } catch (_: Throwable) {
                    null
                }
            }
        }

    private val functionsOrNull: FirebaseFunctions?
        get() {
            if (overrideFunctions != null) return overrideFunctions
            if (appContext == null) return null
            if (!ensureFirebaseInitialized()) return null
            return try {
                FirebaseFunctions.getInstance(FirebaseApp.getInstance(), CALLABLE_FUNCTIONS_REGION)
            } catch (_: Throwable) {
                try {
                    FirebaseFunctions.getInstance(CALLABLE_FUNCTIONS_REGION)
                } catch (_: Throwable) {
                    try {
                        FirebaseFunctions.getInstance()
                    } catch (_: Throwable) {
                        null
                    }
                }
            }
        }

    fun ensureFirebaseInitialized(): Boolean {
        val ctx = appContext ?: return overrideAuth != null || overrideFirestore != null
        return try {
            val existing = FirebaseApp.getApps(ctx)
            val app = if (existing.isNotEmpty()) {
                FirebaseApp.getInstance()
            } else {
                FirebaseApp.initializeApp(ctx)
            }
            app != null
        } catch (e: Throwable) {
            Log.w(TAG, "Firebase initialization skipped or failed: ${e.message}")
            false
        }
    }

    /**
     * Resolves the Web OAuth 2.0 Client ID (`client_type == 3`) generated by Google Services
     * Gradle Plugin from `app/google-services.json` (`R.string.default_web_client_id`).
     */
    fun resolveWebClientId(context: Context): String {
        return try {
            context.getString(R.string.default_web_client_id).trim()
        } catch (_: Throwable) {
            ""
        }
    }

    fun inspectConfiguration(): FirebaseConnectionStatus {
        val context = appContext ?: return FirebaseConnectionStatus()
        return try {
            if (!ensureFirebaseInitialized()) {
                return FirebaseConnectionStatus()
            }
            val app = FirebaseApp.getInstance()
            val options = app.options
            val dbId = context.getString(R.string.firestore_database_id)
            val webClientId = resolveWebClientId(context)
            val currentUser = try {
                authOrNull?.currentUser
            } catch (_: Throwable) {
                null
            }
            FirebaseConnectionStatus(
                isSdkInitialized = true,
                projectId = options.projectId ?: "",
                applicationId = options.applicationId,
                databaseId = dbId,
                hasOAuthWebClient = webClientId.isNotEmpty(),
                authenticatedUid = currentUser?.uid,
                authenticatedEmail = currentUser?.email,
                lastCloudSyncNote = if (currentUser != null) {
                    "متصل بحساب Firebase (${currentUser.email ?: currentUser.uid})"
                } else {
                    "تم ربط مشروع Firebase (${options.projectId}) وتفعيل Google Sign-In بنجاح"
                }
            )
        } catch (e: Throwable) {
            FirebaseConnectionStatus(
                isSdkInitialized = false,
                lastCloudSyncNote = "تعذر قراءة إعدادات Firebase: ${e.javaClass.simpleName}"
            )
        }
    }

    fun getCurrentFirebaseUser(): FirebaseUser? = authOrNull?.currentUser

    fun getCachedAdminVerification(): AdminVerificationResult {
        synchronized(adminVerificationStateLock) {
            val activeUid = resolveActiveAuthUid()
            val cachedUid = cachedAdminVerification.uid?.trim()?.takeIf { it.isNotEmpty() }
            val uidMismatch = activeUid != null && cachedUid != activeUid
            val signedOutFromActiveAuth = activeUid == null && cachedUid != null

            if (cachedUid == null || uidMismatch || signedOutFromActiveAuth) {
                if (uidMismatch || signedOutFromActiveAuth) {
                    verificationEpoch.incrementAndGet()
                }
                lastAdminSeriesCatalog = emptyList()
                cachedServerOwnerGuardDoc = null
                cachedServerOwnerGuardUid = null
                cachedServerManagedUserDoc = null
                cachedServerManagedUserUid = null
                val unauthed = AdminVerificationResult(
                    isVerifiedAdmin = false,
                    isPrimaryOwner = false,
                    role = AdminRole.NONE,
                    uid = activeUid,
                    reason = "لا توجد جلسة مالك موثقة"
                )
                cachedAdminVerificationEpoch = 0L
                cachedAdminVerification = unauthed
                return unauthed
            }
            if (!cachedAdminVerification.isVerifiedAdmin) {
                lastAdminSeriesCatalog = emptyList()
            }
            return cachedAdminVerification
        }
    }

    private enum class OwnerGuardVerificationOutcome {
        MATCHED_PRIMARY_OWNER,
        PRIMARY_OWNER_MISSING_ADMIN_PRIMARY_FLAG,
        CONFIRMED_SECONDARY_OWNER,
        SECONDARY_OWNER_CONFLICTS_WITH_ADMIN_PRIMARY_FLAG,
        GUARD_MISSING,
        PRIMARY_UID_MISMATCH,
        INVALID_ACTIVE_OWNERS_LIST,
        READ_NETWORK_ERROR
    }

    private fun evaluateOwnerGuardForOwner(
        cleanUid: String,
        isPrimaryFlagInAdminDoc: Boolean,
        ownerGuardDoc: Map<String, Any?>?,
        ownerGuardReadFailed: Boolean
    ): OwnerGuardVerificationOutcome {
        if (ownerGuardReadFailed) {
            return OwnerGuardVerificationOutcome.READ_NETWORK_ERROR
        }
        if (ownerGuardDoc == null) {
            return OwnerGuardVerificationOutcome.GUARD_MISSING
        }
        val guardPrimaryUid = ownerGuardDoc["primaryOwnerUid"]?.toString()?.trim()
        if (guardPrimaryUid.isNullOrEmpty() || guardPrimaryUid.length > 128) {
            return OwnerGuardVerificationOutcome.PRIMARY_UID_MISMATCH
        }
        val rawActiveList = ownerGuardDoc["activeOwnerUids"]
        val activeOwnersList = (rawActiveList as? List<*>)
            ?.mapNotNull { (it as? String)?.trim()?.takeIf { s -> s.isNotEmpty() && s.length <= 128 } }
        val isValidActiveList = rawActiveList is List<*> &&
            activeOwnersList != null &&
            activeOwnersList.size == rawActiveList.size &&
            activeOwnersList.isNotEmpty() &&
            activeOwnersList.size <= 5 &&
            activeOwnersList[0] == guardPrimaryUid

        if (guardPrimaryUid == cleanUid) {
            if (rawActiveList != null) {
                if (!isValidActiveList || !activeOwnersList!!.contains(cleanUid)) {
                    return OwnerGuardVerificationOutcome.INVALID_ACTIVE_OWNERS_LIST
                }
            }
            return if (isPrimaryFlagInAdminDoc) {
                OwnerGuardVerificationOutcome.MATCHED_PRIMARY_OWNER
            } else {
                OwnerGuardVerificationOutcome.PRIMARY_OWNER_MISSING_ADMIN_PRIMARY_FLAG
            }
        }

        // guardPrimaryUid != cleanUid
        if (isPrimaryFlagInAdminDoc) {
            return OwnerGuardVerificationOutcome.PRIMARY_UID_MISMATCH
        }
        if (!isValidActiveList || activeOwnersList == null || !activeOwnersList.contains(cleanUid)) {
            return OwnerGuardVerificationOutcome.PRIMARY_UID_MISMATCH
        }
        return OwnerGuardVerificationOutcome.CONFIRMED_SECONDARY_OWNER
    }

    /**
     * Evaluates the fields of `/admins/{uid}` (`role == "owner"` or `"admin"` and `enabled == true`),
     * checks `/managed_users/{uid}` suspension status (`isSuspended == true`),
     * and verifies Owner identity (Primary Owner vs Confirmed Secondary Owner vs Fail-Closed unconfirmed)
     * against `/app_config/owner_guard`.
     *
     * Guards against stale/late events via [expectedEpoch] and active UID checks:
     * - If [expectedEpoch] is provided and no longer matches [verificationEpoch], or if an active
     *   authenticated UID exists and differs from [uid], the evaluation is rejected as stale and
     *   never overwrites [cachedAdminVerification] or [cachedServerOwnerGuardDoc].
     */
    fun evaluateAdminDocumentFields(
        exists: Boolean,
        data: Map<String, Any?>?,
        uid: String,
        fallbackEmail: String? = null,
        ownerGuardData: Map<String, Any?>? = null,
        managedUserData: Map<String, Any?>? = null,
        ownerGuardReadFailed: Boolean = false,
        ownerGuardConfirmedMissing: Boolean = false,
        expectedEpoch: Long? = null
    ): AdminVerificationResult {
        synchronized(adminVerificationStateLock) {
            val cleanUid = uid.trim()
            val currentActiveUid = resolveActiveAuthUid()
            val currentEpoch = verificationEpoch.get()
            if (expectedEpoch != null && expectedEpoch != currentEpoch) {
                if (cleanUid.isNotEmpty() &&
                    currentActiveUid != null &&
                    currentActiveUid == cleanUid &&
                    cachedAdminVerification.uid?.trim() == cleanUid &&
                    cachedAdminVerificationEpoch == currentEpoch &&
                    currentEpoch > 0L
                ) {
                    return cachedAdminVerification
                }
                return AdminVerificationResult(
                    isVerifiedAdmin = false,
                    isPrimaryOwner = false,
                    role = AdminRole.NONE,
                    uid = currentActiveUid,
                    email = null,
                    reason = "تم تجاهل نتيجة تحقق قديمة (تغير جيل الجلسة أثناء التحقق)"
                )
            }
            if (cleanUid.isNotEmpty() && currentActiveUid != null && currentActiveUid != cleanUid) {
                return AdminVerificationResult(
                    isVerifiedAdmin = false,
                    isPrimaryOwner = false,
                    role = AdminRole.NONE,
                    uid = currentActiveUid,
                    email = null,
                    reason = "تم تجاهل نتيجة تحقق قديمة لأن UID الجلسة تغير أثناء التحقق"
                )
            }

            val previousUid = cachedAdminVerification.uid?.trim()
            if (previousUid != null && previousUid != cleanUid) {
                verificationEpoch.incrementAndGet()
                lastAdminSeriesCatalog = emptyList()
                cachedServerOwnerGuardDoc = null
                cachedServerOwnerGuardUid = null
                cachedServerManagedUserDoc = null
                cachedServerManagedUserUid = null
            }
            if (cachedServerOwnerGuardUid != null && cachedServerOwnerGuardUid != cleanUid) {
                cachedServerOwnerGuardDoc = null
                cachedServerOwnerGuardUid = null
            }
            if (cachedServerManagedUserUid != null && cachedServerManagedUserUid != cleanUid) {
                cachedServerManagedUserDoc = null
                cachedServerManagedUserUid = null
            }

            if (cleanUid.isEmpty()) {
                lastAdminSeriesCatalog = emptyList()
                cachedServerOwnerGuardDoc = null
                cachedServerOwnerGuardUid = null
                cachedServerManagedUserDoc = null
                cachedServerManagedUserUid = null
                val unauthed = AdminVerificationResult(
                    isVerifiedAdmin = false,
                    isPrimaryOwner = false,
                    role = AdminRole.NONE,
                    uid = null,
                    email = null,
                    reason = "لم يتم تسجيل الدخول عبر Firebase Authentication"
                )
                cachedAdminVerificationEpoch = verificationEpoch.get()
                cachedAdminVerification = unauthed
                return unauthed
            }

            if (managedUserData != null) {
                cachedServerManagedUserDoc = managedUserData.toMap()
                cachedServerManagedUserUid = cleanUid
            }
            val resolvedManagedUser = managedUserData
                ?: (if (cachedServerManagedUserUid == cleanUid) cachedServerManagedUserDoc else null)
                ?: getStoredManagedUserDocument(cleanUid)
            val isAccountSuspended = (resolvedManagedUser?.get("isSuspended") as? Boolean) == true
            if (isAccountSuspended) {
                lastAdminSeriesCatalog = emptyList()
                cachedServerOwnerGuardDoc = null
                cachedServerOwnerGuardUid = null
                val suspendedResult = AdminVerificationResult(
                    isVerifiedAdmin = false,
                    isPrimaryOwner = false,
                    role = AdminRole.NONE,
                    uid = cleanUid,
                    email = fallbackEmail,
                    reason = "رفض الوصول الإداري: الحساب معلق (isSuspended == true في /managed_users/$cleanUid)"
                )
                cachedAdminVerificationEpoch = verificationEpoch.get()
                cachedAdminVerification = suspendedResult
                return suspendedResult
            }

            if (!exists || data == null) {
                lastAdminSeriesCatalog = emptyList()
                cachedServerOwnerGuardDoc = null
                cachedServerOwnerGuardUid = null
                val nonAdmin = AdminVerificationResult(
                    isVerifiedAdmin = false,
                    isPrimaryOwner = false,
                    role = AdminRole.USER,
                    uid = cleanUid,
                    email = fallbackEmail,
                    reason = "حساب مستخدم عادي (غير مسجل في مجموعة /admins)"
                )
                cachedAdminVerificationEpoch = verificationEpoch.get()
                cachedAdminVerification = nonAdmin
                return nonAdmin
            }

            val docUidField = data["uid"]?.toString()?.trim()
            if (!docUidField.isNullOrEmpty() && docUidField != cleanUid) {
                lastAdminSeriesCatalog = emptyList()
                cachedServerOwnerGuardDoc = null
                cachedServerOwnerGuardUid = null
                val mismatchRes = AdminVerificationResult(
                    isVerifiedAdmin = false,
                    isPrimaryOwner = false,
                    role = AdminRole.NONE,
                    uid = cleanUid,
                    email = fallbackEmail,
                    reason = "رفض التحقق (Fail-Closed): حقل uid في وثيقة /admins/$cleanUid لا يطابق معرف الجلسة"
                )
                cachedAdminVerificationEpoch = verificationEpoch.get()
                cachedAdminVerification = mismatchRes
                return mismatchRes
            }

            val enabled = when (val rawEnabled = data["enabled"]) {
                is Boolean -> rawEnabled
                is String -> rawEnabled.trim().equals("true", ignoreCase = true)
                is Number -> rawEnabled.toInt() == 1
                else -> false
            }
            val roleStr = data["role"]?.toString()?.trim()?.trim('"', '\'')
            val parsedRole = AdminRole.fromFirestoreValue(roleStr)
            val isVerified = enabled && parsedRole.hasAdminDashboardAccess
            if (!isVerified) {
                lastAdminSeriesCatalog = emptyList()
            }

            val isPrimaryFlagInAdminDoc = data["isPrimaryOwner"] == true
            if (!isVerified ||
                parsedRole != AdminRole.OWNER ||
                ownerGuardReadFailed ||
                ownerGuardConfirmedMissing
            ) {
                cachedServerOwnerGuardDoc = null
                cachedServerOwnerGuardUid = null
            } else if (ownerGuardData != null) {
                cachedServerOwnerGuardDoc = ownerGuardData.toMap()
                cachedServerOwnerGuardUid = cleanUid
            }

            // Use server-verified owner_guard bound strictly to cleanUid when an /admins/{uid} update omits ownerGuardData
            val resolvedOwnerGuard = if (ownerGuardReadFailed || ownerGuardConfirmedMissing) {
                null
            } else {
                ownerGuardData
                    ?: (if (cachedServerOwnerGuardUid == cleanUid) cachedServerOwnerGuardDoc else null)
                    ?: (if (isRobolectricWithoutEmulatorEnv) getStoredOwnerGuardDocument() else null)
            }

            val guardOutcome = if (isVerified && parsedRole == AdminRole.OWNER) {
                evaluateOwnerGuardForOwner(
                    cleanUid = cleanUid,
                    isPrimaryFlagInAdminDoc = isPrimaryFlagInAdminDoc,
                    ownerGuardDoc = resolvedOwnerGuard,
                    ownerGuardReadFailed = ownerGuardReadFailed
                )
            } else {
                null
            }

            val isVerifiedPrimaryOwner = guardOutcome == OwnerGuardVerificationOutcome.MATCHED_PRIMARY_OWNER
            val isConfirmedSecondaryOwner = guardOutcome == OwnerGuardVerificationOutcome.CONFIRMED_SECONDARY_OWNER
            if (!isVerifiedPrimaryOwner && !isConfirmedSecondaryOwner) {
                cachedServerOwnerGuardDoc = null
                cachedServerOwnerGuardUid = null
            }

            if (cleanUid.isNotEmpty() && isRobolectricWithoutEmulatorEnv) {
                synchronized(inMemoryFirestoreLock) {
                    val storedCopy = LinkedHashMap<String, Any>()
                    for ((k, v) in data) {
                        if (v != null) storedCopy[k] = v
                    }
                    inMemoryAdminDocs[cleanUid] = storedCopy
                }
            }

            val docEmail = data["email"]?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            val effectiveRole = when {
                isVerified -> parsedRole
                enabled && parsedRole == AdminRole.MODERATOR -> AdminRole.MODERATOR
                else -> AdminRole.USER
            }

            val reasonMessage = when {
                !enabled ->
                    "وثيقة الصلاحية (admins/$cleanUid) موجودة ولكن الحقل enabled ليس true"
                !isVerified && effectiveRole == AdminRole.MODERATOR ->
                    "تم التحقق من صلاحية مشرف محتوى عبر Cloud Firestore (admins/$cleanUid)"
                !isVerified ->
                    "وثيقة الصلاحية (admins/$cleanUid) لا تملك دور owner أو admin (القيمة الحالية: ${roleStr ?: "فارغ"})"
                isVerifiedPrimaryOwner ->
                    "تم التحقق من صلاحية المالك الرئيسي (Primary Owner) عبر Cloud Firestore (admins/$cleanUid + app_config/owner_guard)"
                isConfirmedSecondaryOwner ->
                    "تم التحقق من صلاحية مالك ثانوي (Secondary Owner) عبر Cloud Firestore (admins/$cleanUid + app_config/owner_guard)"
                parsedRole == AdminRole.OWNER && guardOutcome == OwnerGuardVerificationOutcome.PRIMARY_OWNER_MISSING_ADMIN_PRIMARY_FLAG ->
                    "تعذر تأكيد صفة المالك الأساسي (Fail-Closed): وثيقة (app_config/owner_guard) تطابق معرف الجلسة ولكن الحقل isPrimaryOwner غير مفعّل في (admins/$cleanUid)"
                parsedRole == AdminRole.OWNER && guardOutcome == OwnerGuardVerificationOutcome.READ_NETWORK_ERROR ->
                    "تعذر التحقق من وثيقة الحماية /app_config/owner_guard بسبب خطأ قراءة أو اتصال بالخادم — تم حجب صلاحية المالك الرئيسي (Fail-Closed)"
                parsedRole == AdminRole.OWNER && guardOutcome == OwnerGuardVerificationOutcome.GUARD_MISSING ->
                    "وثيقة الحماية (app_config/owner_guard غير موجودة) — تم حجب صلاحية المالك الرئيسي (Fail-Closed)"
                parsedRole == AdminRole.OWNER && guardOutcome == OwnerGuardVerificationOutcome.PRIMARY_UID_MISMATCH ->
                    "الحقل primaryOwnerUid لا يطابق معرف الجلسة في وثيقة (app_config/owner_guard) — تم حجب صلاحية المالك الرئيسي"
                parsedRole == AdminRole.OWNER && guardOutcome == OwnerGuardVerificationOutcome.INVALID_ACTIVE_OWNERS_LIST ->
                    "قائمة activeOwnerUids في وثيقة (app_config/owner_guard) غير صالحة أو لا تتضمن معرف الجلسة — تم حجب صلاحية المالك الرئيسي"
                else ->
                    "تم التحقق من صلاحية ${parsedRole.arabicLabel} عبر Cloud Firestore (admins/$cleanUid)"
            }

            val verifiedResult = AdminVerificationResult(
                isVerifiedAdmin = isVerified,
                isPrimaryOwner = isVerifiedPrimaryOwner,
                role = effectiveRole,
                uid = cleanUid,
                email = fallbackEmail ?: docEmail,
                reason = reasonMessage
            )
            cachedAdminVerificationEpoch = verificationEpoch.get()
            cachedAdminVerification = verifiedResult
            return verifiedResult
        }
    }

    /**
     * Formats a Firestore read failure on `admins/{uid}` with the exact `FirebaseFirestoreException.code`
     * and raw message without ever masking connection/permission errors as a missing document.
     */
    fun formatAdminVerificationFirestoreError(
        exception: Exception,
        uid: String,
        email: String?
    ): AdminVerificationResult {
        val firestoreEx = exception as? com.google.firebase.firestore.FirebaseFirestoreException
        val codeLabel = firestoreEx?.code?.name ?: exception.javaClass.simpleName
        val rawMsg = exception.message?.trim()?.takeIf { it.isNotEmpty() }
            ?: exception.localizedMessage?.trim()?.takeIf { it.isNotEmpty() }
            ?: codeLabel
        return AdminVerificationResult(
            isVerifiedAdmin = false,
            isPrimaryOwner = false,
            role = AdminRole.NONE,
            uid = uid,
            email = email,
            reason = "فشل التحقق من وثيقة المالك (admins/$uid) من خادم Firestore [الكود: $codeLabel]: $rawMsg"
        )
    }

    private fun isVerificationSessionStillValid(expectedUid: String, expectedEpoch: Long): Boolean {
        val currentActiveUid = resolveActiveAuthUid()
        return currentActiveUid != null &&
            currentActiveUid == expectedUid &&
            verificationEpoch.get() == expectedEpoch
    }

    private fun buildStaleVerificationResult(expectedUid: String): AdminVerificationResult {
        synchronized(adminVerificationStateLock) {
            val cleanExpected = expectedUid.trim()
            val currentActiveUid = resolveActiveAuthUid()
            val currentEpoch = verificationEpoch.get()
            if (cleanExpected.isNotEmpty() &&
                currentActiveUid != null &&
                currentActiveUid == cleanExpected &&
                cachedAdminVerification.uid?.trim() == cleanExpected &&
                cachedAdminVerificationEpoch == currentEpoch &&
                currentEpoch > 0L
            ) {
                return cachedAdminVerification
            }
            val reason = if (currentActiveUid == null || currentActiveUid != cleanExpected) {
                "تم تجاهل نتيجة التحقق لأن UID الجلسة تغير أو تم تسجيل الخروج أثناء التحقق"
            } else {
                "تم تجاهل نتيجة تحقق قديمة لأن جيل التحقق تغير"
            }
            return AdminVerificationResult(
                isVerifiedAdmin = false,
                isPrimaryOwner = false,
                role = AdminRole.NONE,
                uid = currentActiveUid,
                email = null,
                reason = reason
            )
        }
    }

    /**
     * Verifies whether the currently signed-in `FirebaseAuth` user has an active `/admins/{uid}`
     * document in Cloud Firestore with `enabled == true` and `role in ['owner', 'admin']`,
     * checks `/managed_users/{uid}` for suspension (`isSuspended == true`),
     * and checks `/app_config/owner_guard` from the server for EVERY active `role == 'owner'`
     * document (without requiring `isPrimaryOwner == true` as a precondition).
     * Queries `Source.SERVER` strictly without falling back to stale local cache on failure,
     * and validates session UID and [verificationEpoch] after every suspended call so a late
     * response can never reinstate a previous user's privileges after sign-out or account switch.
     */
    suspend fun verifyCurrentUserAdminRole(): AdminVerificationResult {
        val currentUser = authOrNull?.currentUser
        if (currentUser == null || currentUser.uid.isBlank()) {
            val simUid = _simulatedActiveAuthUid?.trim()?.takeIf { it.isNotEmpty() }
            if (simUid != null) {
                val startEpoch = synchronized(adminVerificationStateLock) {
                    if (lastKnownActiveAuthUid != simUid) {
                        lastKnownActiveAuthUid = simUid
                        cachedAdminVerificationEpoch = 0L
                        verificationEpoch.incrementAndGet()
                    } else {
                        verificationEpoch.get().let { if (it == 0L) verificationEpoch.incrementAndGet() else it }
                    }
                }
                val delayMs = simulatedAdminVerificationDelayMsForTest
                if (delayMs > 0L) {
                    kotlinx.coroutines.delay(delayMs)
                }
                if (resolveActiveAuthUid() != simUid || verificationEpoch.get() != startEpoch) {
                    return buildStaleVerificationResult(simUid)
                }
                val guardReadFailed = simulatedOwnerGuardReadFailureForTest != null
                val storedManagedUser = getStoredManagedUserDocument(simUid)
                val storedAdminDoc = getStoredAdminDocument(simUid)
                if (storedAdminDoc != null) {
                    val storedOwnerGuard = if (guardReadFailed) null else getStoredOwnerGuardDocument()
                    val guardConfirmedMissing = !guardReadFailed && storedOwnerGuard == null
                    return evaluateAdminDocumentFields(
                        exists = true,
                        data = storedAdminDoc,
                        uid = simUid,
                        fallbackEmail = cachedAdminVerification.email,
                        ownerGuardData = storedOwnerGuard,
                        managedUserData = storedManagedUser,
                        ownerGuardReadFailed = guardReadFailed,
                        ownerGuardConfirmedMissing = guardConfirmedMissing,
                        expectedEpoch = startEpoch
                    )
                }
                if (storedManagedUser != null && (storedManagedUser["isSuspended"] as? Boolean) == true) {
                    return evaluateAdminDocumentFields(
                        exists = false,
                        data = null,
                        uid = simUid,
                        fallbackEmail = cachedAdminVerification.email,
                        managedUserData = storedManagedUser,
                        expectedEpoch = startEpoch
                    )
                }
                synchronized(adminVerificationStateLock) {
                    if (cachedAdminVerification.uid == simUid && verificationEpoch.get() == startEpoch) {
                        if (!cachedAdminVerification.isVerifiedAdmin) {
                            lastAdminSeriesCatalog = emptyList()
                        }
                        return cachedAdminVerification
                    }
                }
                return evaluateAdminDocumentFields(
                    exists = false,
                    data = null,
                    uid = simUid,
                    fallbackEmail = null,
                    expectedEpoch = startEpoch
                )
            }
            synchronized(adminVerificationStateLock) {
                lastAdminSeriesCatalog = emptyList()
                cachedServerOwnerGuardDoc = null
                cachedServerOwnerGuardUid = null
                cachedServerManagedUserDoc = null
                cachedServerManagedUserUid = null
                val unauthed = AdminVerificationResult(
                    isVerifiedAdmin = false,
                    isPrimaryOwner = false,
                    role = AdminRole.NONE,
                    uid = null,
                    email = null,
                    reason = "لم يتم تسجيل الدخول عبر Firebase Authentication"
                )
                cachedAdminVerificationEpoch = 0L
                cachedAdminVerification = unauthed
                return unauthed
            }
        }

        val uid = currentUser.uid.trim()
        val capturedEmail = currentUser.email
        val startEpoch = synchronized(adminVerificationStateLock) {
            if (lastKnownActiveAuthUid != uid) {
                lastKnownActiveAuthUid = uid
                lastAdminSeriesCatalog = emptyList()
                cachedServerOwnerGuardDoc = null
                cachedServerOwnerGuardUid = null
                cachedServerManagedUserDoc = null
                cachedServerManagedUserUid = null
                cachedAdminVerificationEpoch = 0L
                verificationEpoch.incrementAndGet()
            } else {
                verificationEpoch.get().let { if (it == 0L) verificationEpoch.incrementAndGet() else it }
            }
        }

        val db = firestoreOrNull
        if (db == null) {
            synchronized(adminVerificationStateLock) {
                lastAdminSeriesCatalog = emptyList()
                val noDb = AdminVerificationResult(
                    isVerifiedAdmin = false,
                    isPrimaryOwner = false,
                    role = AdminRole.NONE,
                    uid = uid,
                    email = capturedEmail,
                    reason = "خدمة Cloud Firestore غير مهيأة"
                )
                cachedAdminVerificationEpoch = startEpoch
                cachedAdminVerification = noDb
                return noDb
            }
        }

        val delayMs = simulatedAdminVerificationDelayMsForTest
        if (delayMs > 0L) {
            kotlinx.coroutines.delay(delayMs)
        }
        if (!isVerificationSessionStillValid(uid, startEpoch)) {
            return buildStaleVerificationResult(uid)
        }

        // Ensure the Firebase Auth ID token is ready and attached before Firestore evaluates request.auth.uid
        runCatching { currentUser.getIdToken(false).await() }
        if (!isVerificationSessionStillValid(uid, startEpoch)) {
            return buildStaleVerificationResult(uid)
        }

        val docRef = db.collection("admins").document(uid)
        return try {
            val snapshot = try {
                docRef.get(com.google.firebase.firestore.Source.SERVER).await()
            } catch (serverErr: Exception) {
                if (serverErr is CancellationException) throw serverErr
                if (!isVerificationSessionStillValid(uid, startEpoch)) {
                    return buildStaleVerificationResult(uid)
                }
                // Refresh ID token once and retry server read; never fall back to local cache
                runCatching { currentUser.getIdToken(true).await() }
                if (!isVerificationSessionStillValid(uid, startEpoch)) {
                    return buildStaleVerificationResult(uid)
                }
                try {
                    docRef.get(com.google.firebase.firestore.Source.SERVER).await()
                } catch (retryErr: Exception) {
                    if (retryErr is CancellationException) throw retryErr
                    throw if (retryErr is com.google.firebase.firestore.FirebaseFirestoreException) {
                        retryErr
                    } else {
                        serverErr
                    }
                }
            }

            if (!isVerificationSessionStillValid(uid, startEpoch)) {
                return buildStaleVerificationResult(uid)
            }

            // Check /managed_users/{uid} on the server if it exists to verify isSuspended
            val managedUserMap: Map<String, Any?>? = try {
                val managedSnap = db.collection("managed_users").document(uid)
                    .get(com.google.firebase.firestore.Source.SERVER)
                    .await()
                if (managedSnap.exists()) {
                    managedSnap.data ?: mapOf(
                        "isSuspended" to runCatching { managedSnap.getBoolean("isSuspended") }.getOrNull(),
                        "role" to runCatching { managedSnap.getString("role") }.getOrNull()
                    )
                } else {
                    null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }

            if (!isVerificationSessionStillValid(uid, startEpoch)) {
                return buildStaleVerificationResult(uid)
            }

            val dataMap = snapshot.data ?: if (snapshot.exists()) {
                mapOf(
                    "uid" to runCatching { snapshot.getString("uid") }.getOrNull(),
                    "enabled" to runCatching { snapshot.getBoolean("enabled") }.getOrNull(),
                    "role" to runCatching { snapshot.getString("role") }.getOrNull(),
                    "email" to runCatching { snapshot.getString("email") }.getOrNull(),
                    "isPrimaryOwner" to runCatching { snapshot.getBoolean("isPrimaryOwner") }.getOrNull()
                )
            } else {
                null
            }

            val isEnabledAdminDoc = when (val rawEnabled = dataMap?.get("enabled")) {
                is Boolean -> rawEnabled
                is String -> rawEnabled.trim().equals("true", ignoreCase = true)
                is Number -> rawEnabled.toInt() == 1
                else -> false
            }
            val isOwnerDocument = snapshot.exists() &&
                dataMap != null &&
                isEnabledAdminDoc &&
                dataMap["role"]?.toString()?.trim()?.trim('"', '\'')?.equals("owner", ignoreCase = true) == true

            var ownerGuardReadFailed = false
            var ownerGuardConfirmedMissing = false
            val ownerGuardMap: Map<String, Any?>? = if (isOwnerDocument) {
                try {
                    simulatedOwnerGuardReadFailureForTest?.let { throw it }
                    val guardSnap = db.collection("app_config").document("owner_guard")
                        .get(com.google.firebase.firestore.Source.SERVER)
                        .await()
                    if (!isVerificationSessionStillValid(uid, startEpoch)) {
                        return buildStaleVerificationResult(uid)
                    }
                    if (guardSnap.exists()) {
                        guardSnap.data ?: mapOf(
                            "primaryOwnerUid" to runCatching { guardSnap.getString("primaryOwnerUid") }.getOrNull(),
                            "activeOwnerUids" to runCatching { guardSnap.get("activeOwnerUids") }.getOrNull()
                        )
                    } else {
                        ownerGuardConfirmedMissing = true
                        null
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    handleFirestoreError(e, OperationType.GET, "app_config/owner_guard")
                    ownerGuardReadFailed = true
                    null
                }
            } else {
                null
            }

            if (!isVerificationSessionStillValid(uid, startEpoch)) {
                return buildStaleVerificationResult(uid)
            }

            val verifiedResult = evaluateAdminDocumentFields(
                exists = snapshot.exists(),
                data = dataMap,
                uid = uid,
                fallbackEmail = capturedEmail,
                ownerGuardData = ownerGuardMap,
                managedUserData = managedUserMap,
                ownerGuardReadFailed = ownerGuardReadFailed,
                ownerGuardConfirmedMissing = ownerGuardConfirmedMissing,
                expectedEpoch = startEpoch
            )
            val rebindCallback = synchronized(adminVerificationStateLock) {
                if (isVerificationSessionStillValid(uid, startEpoch)) {
                    rebindActiveFirestoreRoleListenersCallback
                } else {
                    null
                }
            }
            rebindCallback?.invoke()
            verifiedResult
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isVerificationSessionStillValid(uid, startEpoch)) {
                return buildStaleVerificationResult(uid)
            }
            handleFirestoreError(e, OperationType.GET, docRef.path)
            synchronized(adminVerificationStateLock) {
                if (!isVerificationSessionStillValid(uid, startEpoch)) {
                    return buildStaleVerificationResult(uid)
                }
                lastAdminSeriesCatalog = emptyList()
                cachedServerOwnerGuardDoc = null
                cachedServerOwnerGuardUid = null
                val failed = formatAdminVerificationFirestoreError(e, uid, capturedEmail)
                cachedAdminVerificationEpoch = startEpoch
                cachedAdminVerification = failed
                failed
            }
        }
    }

    /**
     * Atomically initializes `/app_config/owner_guard`, `/admins/{uid}`, and `/managed_users/{uid}`
     * for the founding verified Primary Owner (`elkwmndo8778@gmail.com`) in strict compliance with
     * `firestore.rules` (lines 1649–1661 and 1802–1819):
     * - Requires `email == 'elkwmndo8778@gmail.com'` and `email_verified == true`.
     * - Requires an existing `/admins/{uid}` document with `role == 'owner'` and `enabled == true`.
     * - Requires `/app_config/owner_guard` to be currently missing (`get(ownerGuardPath()) == null`)
     *   or already pointing `primaryOwnerUid == uid`.
     * - Executes a single atomic `WriteBatch` writing `/app_config/owner_guard`, `/admins/{uid}`
     *   (`isPrimaryOwner = true`), and `/managed_users/{uid}` (`role = 'owner'`, `isSuspended = false`).
     */
    suspend fun bootstrapFoundingPrimaryOwnerInFirestore(): Result<AdminVerificationResult> {
        val currentUser = authOrNull?.currentUser
        val activeUid = currentUser?.uid?.trim()?.takeIf { it.isNotEmpty() }
            ?: _simulatedActiveAuthUid?.trim()?.takeIf { it.isNotEmpty() }
            ?: return Result.failure(SecurityException("PERMISSION_DENIED: يجب تسجيل الدخول بحساب المالك الأساسي أولاً"))

        val activeEmail = currentUser?.email?.trim()?.takeIf { it.isNotEmpty() }
            ?: cachedAdminVerification.email?.trim()?.takeIf { it.isNotEmpty() }
            ?: getStoredAdminDocument(activeUid)?.get("email")?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            ?: ""

        if (!activeEmail.equals(FOUNDING_PRIMARY_OWNER_EMAIL, ignoreCase = true)) {
            return Result.failure(
                SecurityException("PERMISSION_DENIED: تهيئة سجل owner_guard مسموحة حصرياً للبريد المؤسس الموثق ($FOUNDING_PRIMARY_OWNER_EMAIL)")
            )
        }
        if (currentUser != null && !currentUser.isEmailVerified) {
            return Result.failure(
                SecurityException("PERMISSION_DENIED: يجب أن يكون البريد الإلكتروني للمالك الأساسي موثقاً (email_verified == true)")
            )
        }

        val nowMs = resolveEstimatedServerNowMs().coerceAtLeast(1L)

        if (isRobolectricWithoutEmulatorEnv) {
            synchronized(inMemoryFirestoreLock) {
                val existingAdmin = inMemoryAdminDocs[activeUid]
                    ?: return Result.failure(
                        SecurityException("PERMISSION_DENIED: لا توجد وثيقة /admins/$activeUid مفعّلة بدور owner لتهيئة owner_guard")
                    )
                val roleStr = existingAdmin["role"]?.toString()?.trim().orEmpty()
                val enabledFlag = (existingAdmin["enabled"] as? Boolean) == true
                if (!enabledFlag || !roleStr.equals("owner", ignoreCase = true)) {
                    return Result.failure(
                        SecurityException("PERMISSION_DENIED: وثيقة /admins/$activeUid ليست بدور owner مفعّل")
                    )
                }
                val existingGuard = inMemoryOwnerGuardDoc
                if (existingGuard != null) {
                    val existingPrimary = (existingGuard["primaryOwnerUid"] as? String)?.trim().orEmpty()
                    if (existingPrimary.isNotEmpty() && existingPrimary != activeUid) {
                        return Result.failure(
                            SecurityException("PERMISSION_DENIED: سجل owner_guard مرتبط بمالك أساسي آخر ولا يمكن تغييره")
                        )
                    }
                    // Under firestore.rules:1658, if owner_guard already exists and /admins/{uid} lacks isPrimaryOwner==true,
                    // Subcase C1 requires get(ownerGuardPath()) == null unless resource.data already has isPrimaryOwner==true.
                    val alreadyPrimaryDoc = (existingAdmin["isPrimaryOwner"] as? Boolean) == true &&
                        (existingAdmin["uid"] as? String)?.trim() == activeUid
                    if (!alreadyPrimaryDoc) {
                        return Result.failure(
                            SecurityException("PERMISSION_DENIED: قواعد Firestore تشترط أن يكون owner_guard غير موجود عند ترقية وثيقة المالك الأساسي لأول مرة")
                        )
                    }
                }
                val existingDisplayName = (existingAdmin["displayName"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
                    ?: (inMemoryManagedUsersDocs[activeUid]?.get("displayName") as? String)?.trim()?.takeIf { it.isNotEmpty() }
                    ?: "المالك الأساسي Drama Plus"

                val newGuardDoc = linkedMapOf<String, Any>(
                    "primaryOwnerUid" to activeUid,
                    "activeOwnerUids" to listOf(activeUid),
                    "updatedAtEpochMs" to nowMs
                )
                val newAdminDoc = linkedMapOf<String, Any>(
                    "uid" to activeUid,
                    "email" to FOUNDING_PRIMARY_OWNER_EMAIL,
                    "displayName" to existingDisplayName,
                    "role" to "owner",
                    "enabled" to true,
                    "isPrimaryOwner" to true,
                    "updatedAtEpochMs" to nowMs
                )
                val newManagedDoc = linkedMapOf<String, Any>(
                    "uid" to activeUid,
                    "displayName" to existingDisplayName,
                    "email" to FOUNDING_PRIMARY_OWNER_EMAIL,
                    "role" to "owner",
                    "isPremium" to true,
                    "isSuspended" to false,
                    "lastActiveLabel" to "نشط الآن",
                    "updatedAtEpochMs" to nowMs,
                    "updatedByUid" to activeUid
                )
                inMemoryOwnerGuardDoc = newGuardDoc
                inMemoryAdminDocs[activeUid] = newAdminDoc
                inMemoryManagedUsersDocs[activeUid] = newManagedDoc
            }
            val verified = verifyCurrentUserAdminRole()
            return if (verified.isVerifiedAdmin && verified.isPrimaryOwner) {
                Result.success(verified)
            } else {
                Result.failure(IllegalStateException(verified.reason))
            }
        }

        val db = firestoreOrNull
            ?: return Result.failure(IllegalStateException("خدمة Cloud Firestore غير مهيأة"))

        return try {
            if (currentUser != null) {
                runCatching { currentUser.getIdToken(true).await() }
            }
            val adminRef = db.collection("admins").document(activeUid)
            val guardRef = db.collection("app_config").document("owner_guard")
            val managedRef = db.collection("managed_users").document(activeUid)

            val adminSnap = try {
                adminRef.get(com.google.firebase.firestore.Source.SERVER).await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.GET, "admins/$activeUid")
                return Result.failure(
                    IllegalStateException("فشل قراءة وثيقة /admins/$activeUid من الخادم: ${e.message}", e)
                )
            }
            if (!adminSnap.exists()) {
                return Result.failure(
                    SecurityException("PERMISSION_DENIED: لا توجد وثيقة /admins/$activeUid في Firestore")
                )
            }
            val adminData = adminSnap.data.orEmpty()
            val roleStr = adminData["role"]?.toString()?.trim().orEmpty()
            val enabledFlag = (adminData["enabled"] as? Boolean) == true
            if (!enabledFlag || !roleStr.equals("owner", ignoreCase = true)) {
                return Result.failure(
                    SecurityException("PERMISSION_DENIED: وثيقة /admins/$activeUid ليست بدور owner مفعّل")
                )
            }

            val guardSnap = try {
                guardRef.get(com.google.firebase.firestore.Source.SERVER).await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.GET, "app_config/owner_guard")
                return Result.failure(
                    IllegalStateException("فشل قراءة /app_config/owner_guard قبل التهيئة [READ_OWNER_GUARD]: ${e.message}", e)
                )
            }
            if (guardSnap.exists()) {
                val existingPrimary = guardSnap.getString("primaryOwnerUid")?.trim().orEmpty()
                if (existingPrimary.isNotEmpty() && existingPrimary != activeUid) {
                    return Result.failure(
                        SecurityException("PERMISSION_DENIED: سجل owner_guard مرتبط بمالك أساسي آخر")
                    )
                }
            }

            val displayName = (adminData["displayName"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
                ?: currentUser?.displayName?.trim()?.takeIf { it.isNotEmpty() }
                ?: "المالك الأساسي Drama Plus"

            val guardPayload = linkedMapOf<String, Any>(
                "primaryOwnerUid" to activeUid,
                "activeOwnerUids" to listOf(activeUid),
                "updatedAtEpochMs" to nowMs
            )
            val adminPayload = linkedMapOf<String, Any>(
                "uid" to activeUid,
                "email" to FOUNDING_PRIMARY_OWNER_EMAIL,
                "displayName" to displayName,
                "role" to "owner",
                "enabled" to true,
                "isPrimaryOwner" to true,
                "updatedAtEpochMs" to nowMs
            )
            val managedPayload = linkedMapOf<String, Any>(
                "uid" to activeUid,
                "displayName" to displayName,
                "email" to FOUNDING_PRIMARY_OWNER_EMAIL,
                "role" to "owner",
                "isPremium" to true,
                "isSuspended" to false,
                "lastActiveLabel" to "نشط الآن",
                "updatedAtEpochMs" to nowMs,
                "updatedByUid" to activeUid
            )

            val batch = db.batch()
            if (!guardSnap.exists()) {
                batch.set(guardRef, guardPayload)
            }
            batch.set(adminRef, adminPayload)
            batch.set(managedRef, managedPayload)
            try {
                batch.commit().await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.UPDATE, "app_config/owner_guard+admins/$activeUid+managed_users/$activeUid")
                return Result.failure(
                    IllegalStateException("فشل حفظ حزمة التوثيق الذرية [COMMIT_BATCH -> app_config/owner_guard + admins/$activeUid + managed_users/$activeUid]: ${e.message}", e)
                )
            }

            val verified = verifyCurrentUserAdminRole()
            if (verified.isVerifiedAdmin && verified.isPrimaryOwner) {
                Result.success(verified)
            } else {
                Result.failure(IllegalStateException(verified.reason))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "app_config/owner_guard+admins/$activeUid")
            Result.failure(e)
        }
    }

    /**
     * Attaches a real-time `AuthStateListener` and coordinated Firestore `SnapshotListener`s on:
     * - `/admins/{currentUser.uid}`
     * - `/app_config/owner_guard` (when `/admins/{uid}` is an active `role == 'owner'`, regardless of `isPrimaryOwner`)
     * - `/managed_users/{currentUser.uid}` (to detect mid-session suspension `isSuspended == true` in real time)
     *
     * Guarantees:
     * - Removes any previous `AuthStateListener` and `SnapshotListener` registrations before attaching new ones.
     * - Captures `uid` and `listenerEpoch` per auth session and ignores any late callback whose `uid` or
     *   `observerToken` no longer matches the active session.
     * - Prevents startup race between `/admins/{uid}` and `/app_config/owner_guard` by waiting for a server
     *   `owner_guard` snapshot before classifying any `role == 'owner'` account as Primary or Secondary Owner,
     *   and never relies on stale cached `owner_guard` snapshots to prove Primary Owner identity.
     * - Returns a unique session token that the caller (`DramaPlusViewModel.onCleared()`) passes to
     *   [stopObservingAdminRoleChanges] so tearing down an old ViewModel never detaches a newer ViewModel's listeners.
     */
    fun observeAdminRoleChanges(
        onUpdate: (AdminVerificationResult, FirebaseUser?) -> Unit
    ): Long {
        val sessionToken = observerSessionSeq.incrementAndGet()
        synchronized(adminVerificationStateLock) {
            stopObservingAdminRoleChanges(sessionToken = null)
            activeObserverSessionToken = sessionToken
        }
        val auth = authOrNull ?: return sessionToken

        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            val user = firebaseAuth.currentUser
            val currentSessionEpoch: Long
            synchronized(adminVerificationStateLock) {
                if (activeObserverSessionToken != sessionToken) {
                    return@AuthStateListener
                }
                removeFirestoreRoleListenersLocked()
                val newUid = user?.uid?.trim()?.takeIf { it.isNotEmpty() }
                currentSessionEpoch = if (lastKnownActiveAuthUid != newUid || newUid == null) {
                    lastKnownActiveAuthUid = newUid
                    cachedAdminVerificationEpoch = 0L
                    verificationEpoch.incrementAndGet()
                } else {
                    verificationEpoch.get().let { if (it == 0L) verificationEpoch.incrementAndGet() else it }
                }
            }

            if (user == null || user.uid.isBlank()) {
                val unauthed = synchronized(adminVerificationStateLock) {
                    if (activeObserverSessionToken != sessionToken) {
                        return@AuthStateListener
                    }
                    lastAdminSeriesCatalog = emptyList()
                    cachedServerOwnerGuardDoc = null
                    cachedServerOwnerGuardUid = null
                    cachedServerManagedUserDoc = null
                    cachedServerManagedUserUid = null
                    val res = AdminVerificationResult(
                        isVerifiedAdmin = false,
                        isPrimaryOwner = false,
                        role = AdminRole.NONE,
                        uid = null,
                        email = null,
                        reason = "لم يتم تسجيل الدخول عبر Firebase Authentication"
                    )
                    cachedAdminVerification = res
                    res
                }
                onUpdate(unauthed, null)
                return@AuthStateListener
            }

            val uid = user.uid.trim()
            val db = firestoreOrNull
            if (db == null) {
                val authOnlyResult = synchronized(adminVerificationStateLock) {
                    if (activeObserverSessionToken != sessionToken) {
                        return@AuthStateListener
                    }
                    lastAdminSeriesCatalog = emptyList()
                    val res = AdminVerificationResult(
                        isVerifiedAdmin = false,
                        isPrimaryOwner = false,
                        role = AdminRole.NONE,
                        uid = uid,
                        email = user.email,
                        reason = "تم تأكيد جلسة Firebase Auth؛ بانتظار توفر Cloud Firestore للتحقق من الصلاحيات"
                    )
                    if (cachedAdminVerification.uid != uid) {
                        cachedAdminVerification = res
                    }
                    cachedAdminVerification
                }
                onUpdate(authOnlyResult, user)
                return@AuthStateListener
            }

            var immediateAuthNotification: AdminVerificationResult? = null
            synchronized(adminVerificationStateLock) {
                if (cachedAdminVerification.uid != uid) {
                    lastAdminSeriesCatalog = emptyList()
                    cachedServerOwnerGuardDoc = null
                    cachedServerOwnerGuardUid = null
                    cachedServerManagedUserDoc = null
                    cachedServerManagedUserUid = null
                    val waiting = AdminVerificationResult(
                        isVerifiedAdmin = false,
                        isPrimaryOwner = false,
                        role = AdminRole.NONE,
                        uid = uid,
                        email = user.email,
                        reason = "جاري انتظار التحقق من وثيقة الصلاحية (admins/$uid) من خادم Cloud Firestore..."
                    )
                    cachedAdminVerification = waiting
                    immediateAuthNotification = waiting
                } else {
                    immediateAuthNotification = cachedAdminVerification
                }
            }
            immediateAuthNotification?.let { onUpdate(it, user) }

            fun isCallbackStillActive(): Boolean {
                val liveUid = authOrNull?.currentUser?.uid?.trim()?.takeIf { it.isNotEmpty() }
                return activeObserverSessionToken == sessionToken &&
                    liveUid == uid &&
                    verificationEpoch.get() >= currentSessionEpoch
            }

            fun bindFirestoreRoleListenersForSession() {
                if (!isCallbackStillActive()) return
                val activeDb = firestoreOrNull
                if (activeDb == null || activeDb !== db) return

                val stateLock = Any()
                var hasAdminSnap = false
                var latestAdminExists = false
                var latestAdminData: Map<String, Any?>? = null
                var hasOwnerGuardSnap = false
                var latestOwnerGuardData: Map<String, Any?>? = null
                var latestOwnerGuardReadFailed = false
                var latestManagedUserData: Map<String, Any?>?
                val shouldPreAttachOwnerGuard: Boolean

                synchronized(adminVerificationStateLock) {
                    if (!isCallbackStillActive()) return
                    removeFirestoreRoleListenersLocked(keepRebindCallback = true)
                    // Never seed owner_guard from stale local cache; wait for live server snapshot
                    latestManagedUserData = if (cachedServerManagedUserUid == uid) cachedServerManagedUserDoc else null
                    shouldPreAttachOwnerGuard = cachedAdminVerification.uid?.trim() == uid &&
                        cachedAdminVerification.isVerifiedAdmin
                }

                fun evaluateCoordinatedSnapshotState() {
                    if (!isCallbackStillActive()) return
                    val adminExists: Boolean
                    val adminData: Map<String, Any?>?
                    val guardReady: Boolean
                    val guardData: Map<String, Any?>?
                    val guardFailed: Boolean
                    val managedData: Map<String, Any?>?

                    synchronized(stateLock) {
                        if (!hasAdminSnap) return
                        adminExists = latestAdminExists
                        adminData = latestAdminData
                        guardReady = hasOwnerGuardSnap
                        guardData = latestOwnerGuardData
                        guardFailed = latestOwnerGuardReadFailed
                        managedData = latestManagedUserData
                    }

                    val isSuspendedNow = (managedData?.get("isSuspended") as? Boolean) == true
                    val isEnabledAdminDoc = when (val rawEnabled = adminData?.get("enabled")) {
                        is Boolean -> rawEnabled
                        is String -> rawEnabled.trim().equals("true", ignoreCase = true)
                        is Number -> rawEnabled.toInt() == 1
                        else -> false
                    }
                    val isOwnerInAdminDoc = adminExists &&
                        adminData != null &&
                        isEnabledAdminDoc &&
                        adminData["role"]?.toString()?.trim()?.trim('"', '\'')?.equals("owner", ignoreCase = true) == true

                    // Prevent Startup Race: if /admins/{uid} is an enabled Owner (regardless of isPrimaryOwner)
                    // and not suspended, wait until /app_config/owner_guard server snapshot arrives
                    // before classifying as Primary Owner or Confirmed Secondary Owner.
                    if (isOwnerInAdminDoc && !isSuspendedNow && !guardReady) {
                        return
                    }

                    val result = evaluateAdminDocumentFields(
                        exists = adminExists,
                        data = adminData,
                        uid = uid,
                        fallbackEmail = user.email,
                        ownerGuardData = if (guardReady) guardData else null,
                        managedUserData = managedData,
                        ownerGuardReadFailed = guardFailed,
                        ownerGuardConfirmedMissing = guardReady && !guardFailed && guardData == null,
                        expectedEpoch = currentSessionEpoch
                    )
                    if (isCallbackStillActive() && result.uid == uid) {
                        onUpdate(result, user)
                    }
                }

                fun ensureOwnerGuardListenerAttached() {
                    synchronized(adminVerificationStateLock) {
                        if (!isCallbackStillActive() || ownerGuardListenerRegistration != null) return
                        val currentDb = firestoreOrNull
                        if (currentDb == null || currentDb !== db) return
                        val guardRef = db.collection("app_config").document("owner_guard")
                        val registered = try {
                            guardRef.addSnapshotListener { guardSnap, guardErr ->
                                if (!isCallbackStillActive()) return@addSnapshotListener
                                if (guardErr != null) {
                                    handleFirestoreError(guardErr, OperationType.GET, guardRef.path)
                                    synchronized(stateLock) {
                                        hasOwnerGuardSnap = true
                                        latestOwnerGuardData = null
                                        latestOwnerGuardReadFailed = true
                                    }
                                    evaluateCoordinatedSnapshotState()
                                    return@addSnapshotListener
                                }
                                if (guardSnap != null) {
                                    if (guardSnap.metadata.isFromCache && !guardSnap.exists()) {
                                        return@addSnapshotListener
                                    }
                                    val parsedGuard = if (guardSnap.exists()) {
                                        guardSnap.data ?: mapOf(
                                            "primaryOwnerUid" to runCatching { guardSnap.getString("primaryOwnerUid") }.getOrNull(),
                                            "activeOwnerUids" to runCatching { guardSnap.get("activeOwnerUids") }.getOrNull()
                                        )
                                    } else {
                                        null
                                    }
                                    synchronized(stateLock) {
                                        hasOwnerGuardSnap = true
                                        latestOwnerGuardData = parsedGuard
                                        latestOwnerGuardReadFailed = false
                                    }
                                    synchronized(adminVerificationStateLock) {
                                        if (isCallbackStillActive()) {
                                            if (parsedGuard != null) {
                                                cachedServerOwnerGuardDoc = parsedGuard.toMap()
                                                cachedServerOwnerGuardUid = uid
                                            } else {
                                                cachedServerOwnerGuardDoc = null
                                                cachedServerOwnerGuardUid = null
                                            }
                                        }
                                    }
                                    evaluateCoordinatedSnapshotState()
                                }
                            }
                        } catch (e: IllegalStateException) {
                            if (e.message?.contains("The client has already been terminated", ignoreCase = true) == true) {
                                null
                            } else {
                                throw e
                            }
                        }
                        if (registered != null && isCallbackStillActive()) {
                            ownerGuardListenerRegistration = registered
                        } else {
                            registered?.let { runCatching { it.remove() } }
                        }
                    }
                }

                if (shouldPreAttachOwnerGuard) {
                    ensureOwnerGuardListenerAttached()
                }

                val managedRef = db.collection("managed_users").document(uid)
                val managedReg = try {
                    managedRef.addSnapshotListener { managedSnap, managedErr ->
                        if (!isCallbackStillActive()) return@addSnapshotListener
                        if (managedErr != null) {
                            return@addSnapshotListener
                        }
                        if (managedSnap != null) {
                            if (managedSnap.metadata.isFromCache && !managedSnap.exists()) {
                                return@addSnapshotListener
                            }
                            val parsedManaged = if (managedSnap.exists()) {
                                managedSnap.data ?: mapOf(
                                    "isSuspended" to runCatching { managedSnap.getBoolean("isSuspended") }.getOrNull(),
                                    "role" to runCatching { managedSnap.getString("role") }.getOrNull()
                                )
                            } else {
                                null
                            }
                            synchronized(stateLock) {
                                latestManagedUserData = parsedManaged
                            }
                            synchronized(adminVerificationStateLock) {
                                if (isCallbackStillActive()) {
                                    cachedServerManagedUserDoc = parsedManaged?.toMap()
                                    cachedServerManagedUserUid = if (parsedManaged != null) uid else null
                                }
                            }
                            evaluateCoordinatedSnapshotState()
                        }
                    }
                } catch (e: IllegalStateException) {
                    if (e.message?.contains("The client has already been terminated", ignoreCase = true) == true) {
                        null
                    } else {
                        throw e
                    }
                }

                val docRef = db.collection("admins").document(uid)
                val adminReg = try {
                    docRef.addSnapshotListener { snapshot, error ->
                        if (!isCallbackStillActive()) return@addSnapshotListener
                        if (error != null) {
                            handleFirestoreError(error, OperationType.GET, docRef.path)
                            val failed = synchronized(adminVerificationStateLock) {
                                if (!isCallbackStillActive()) return@addSnapshotListener
                                lastAdminSeriesCatalog = emptyList()
                                cachedServerOwnerGuardDoc = null
                                cachedServerOwnerGuardUid = null
                                val errRes = formatAdminVerificationFirestoreError(error, uid, user.email)
                                cachedAdminVerificationEpoch = verificationEpoch.get()
                                cachedAdminVerification = errRes
                                errRes
                            }
                            onUpdate(failed, user)
                            return@addSnapshotListener
                        }
                        if (snapshot != null) {
                            // Do NOT allow an initial empty local-cache snapshot to overwrite server state
                            if (snapshot.metadata.isFromCache && !snapshot.exists()) {
                                return@addSnapshotListener
                            }
                            val dataMap = snapshot.data ?: if (snapshot.exists()) {
                                mapOf(
                                    "uid" to runCatching { snapshot.getString("uid") }.getOrNull(),
                                    "enabled" to runCatching { snapshot.getBoolean("enabled") }.getOrNull(),
                                    "role" to runCatching { snapshot.getString("role") }.getOrNull(),
                                    "email" to runCatching { snapshot.getString("email") }.getOrNull(),
                                    "isPrimaryOwner" to runCatching { snapshot.getBoolean("isPrimaryOwner") }.getOrNull()
                                )
                            } else {
                                null
                            }
                            val isActiveAdminOrOwner = snapshot.exists() &&
                                dataMap != null &&
                                (dataMap["enabled"] == true) &&
                                dataMap["role"]?.toString()?.trim()?.lowercase() in setOf("owner", "admin")

                            synchronized(stateLock) {
                                hasAdminSnap = true
                                latestAdminExists = snapshot.exists()
                                latestAdminData = dataMap
                            }

                            if (isActiveAdminOrOwner) {
                                ensureOwnerGuardListenerAttached()
                            } else {
                                synchronized(adminVerificationStateLock) {
                                    ownerGuardListenerRegistration?.let { runCatching { it.remove() } }
                                    ownerGuardListenerRegistration = null
                                }
                                synchronized(stateLock) {
                                    hasOwnerGuardSnap = false
                                    latestOwnerGuardData = null
                                    latestOwnerGuardReadFailed = false
                                }
                            }
                            evaluateCoordinatedSnapshotState()
                        }
                    }
                } catch (e: IllegalStateException) {
                    if (e.message?.contains("The client has already been terminated", ignoreCase = true) == true) {
                        null
                    } else {
                        throw e
                    }
                }

                synchronized(adminVerificationStateLock) {
                    if (isCallbackStillActive()) {
                        managedUserListenerRegistration = managedReg
                        adminDocListenerRegistration = adminReg
                    } else {
                        managedReg?.let { runCatching { it.remove() } }
                        adminReg?.let { runCatching { it.remove() } }
                    }
                }
            }

            synchronized(adminVerificationStateLock) {
                if (isCallbackStillActive()) {
                    rebindActiveFirestoreRoleListenersCallback = { bindFirestoreRoleListenersForSession() }
                }
            }
            bindFirestoreRoleListenersForSession()
        }

        synchronized(adminVerificationStateLock) {
            authStateListener = listener
            registeredAuthStateListenersCounter.incrementAndGet()
        }
        runCatching { auth.addAuthStateListener(listener) }
        return sessionToken
    }

    /**
     * Simulates an incoming Firestore `SnapshotListener` callback in JVM/Robolectric tests,
     * applying the exact same session UID and [verificationEpoch] guards as real Firestore callbacks.
     * Returns `true` if the snapshot was accepted and applied, or `false` if it was rejected as stale.
     */
    fun simulateAdminSnapshotCallbackForTest(
        callbackUid: String,
        callbackEpoch: Long,
        exists: Boolean,
        adminData: Map<String, Any?>?,
        ownerGuardData: Map<String, Any?>? = null,
        managedUserData: Map<String, Any?>? = null,
        onApplied: ((AdminVerificationResult) -> Unit)? = null
    ): Boolean {
        val cleanUid = callbackUid.trim()
        val currentActiveUid = resolveActiveAuthUid()
        if (cleanUid.isEmpty() || currentActiveUid == null || currentActiveUid != cleanUid || verificationEpoch.get() != callbackEpoch) {
            return false
        }
        val result = evaluateAdminDocumentFields(
            exists = exists,
            data = adminData,
            uid = cleanUid,
            ownerGuardData = ownerGuardData,
            managedUserData = managedUserData,
            expectedEpoch = callbackEpoch
        )
        if (resolveActiveAuthUid() != cleanUid || verificationEpoch.get() != callbackEpoch) {
            return false
        }
        onApplied?.invoke(result)
        return true
    }

    /**
     * Enforces server-backed Admin verification (`isAdmin()` in `firestore.rules`) before any Admin operation.
     */
    private suspend fun requireVerifiedAdminUid(): Result<String> {
        val verification = verifyCurrentUserAdminRole()
        val uid = verification.uid?.trim()
        val activeUid = resolveActiveAuthUid()
        if (!verification.isVerifiedAdmin || uid.isNullOrBlank() || activeUid == null || uid != activeUid) {
            return Result.failure(
                SecurityException("رفض الوصول: العملية محجوبة لغير المالك/المدير الموثق عبر Firebase (${verification.reason})")
            )
        }
        return Result.success(uid)
    }

    /**
     * Enforces server-backed Primary Owner verification (`isCallerPrimaryOwner()` in `firestore.rules`):
     * - Caller must be signed in (`uid` non-empty and matching current active session).
     * - `/admins/{uid}` must have `enabled == true`, `role == "owner"`, and `isPrimaryOwner == true`.
     * - `/app_config/owner_guard` must exist, have `primaryOwnerUid == uid`, and have a valid `activeOwnerUids` list.
     * - `/managed_users/{uid}` must not have `isSuspended == true`.
     * Note: This client-side verification is a proactive pre-check; Cloud Firestore security rules remain the final authority.
     */
    suspend fun requireVerifiedPrimaryOwnerUid(): Result<String> {
        val verification = verifyCurrentUserAdminRole()
        val uid = verification.uid?.trim()
        val activeUid = resolveActiveAuthUid()
        if (!verification.isVerifiedAdmin || uid.isNullOrEmpty() || activeUid == null || uid != activeUid) {
            return Result.failure(
                SecurityException("رفض الوصول: العملية تتطلب صلاحية المالك الرئيسي الموثق عبر Firebase (${verification.reason})")
            )
        }
        if (verification.role != AdminRole.OWNER || !verification.isPrimaryOwner) {
            return Result.failure(
                SecurityException(
                    "رفض الوصول: هذه العملية مقصورة حصرياً على المالك الرئيسي (Primary Owner) وفق وثيقة /admins/$uid و /app_config/owner_guard (${verification.reason})"
                )
            )
        }
        return Result.success(uid)
    }

    data class DecodedCoverMetadata(
        val coverToken: String = "crimson_shadow",
        val releaseYear: Int? = null,
        val viewsCount: Long? = null,
        val secondaryCategory: DramaCategory? = null,
        val ageRating: String? = null
    )

    /**
     * Encodes series cover resource and compact display metadata into `coverKey` (<= 120 chars)
     * in strict compliance with `isValidSeriesDoc` in `firestore.rules`.
     */
    fun encodeSeriesCoverKey(series: ShortSeries): String {
        val coverToken = when (series.coverResId) {
            R.drawable.img_series_crimson_shadow_1794480595493 -> "crimson_shadow"
            R.drawable.img_series_desert_falcon_1794480596541 -> "desert_falcon"
            R.drawable.img_series_cairo_nights_1794480598220 -> "cairo_nights"
            R.drawable.img_series_coffee_chaos_1794480599130 -> "coffee_chaos"
            R.drawable.img_series_golden_mirage -> "golden_mirage"
            R.drawable.img_series_midnight_code -> "midnight_code"
            else -> "crimson_shadow"
        }
        val parts = mutableListOf("cover_$coverToken")
        if (series.releaseYear in 1950..2100) {
            parts.add("yr=${series.releaseYear}")
        }
        if (series.viewsCount > 0L) {
            parts.add("vw=${series.viewsCount}")
        }
        series.secondaryCategory?.let { sec ->
            parts.add("sec=${sec.firestoreKey}")
        }
        if (series.ageRating.isNotBlank()) {
            parts.add("age=${series.ageRating.replace("|", "").take(10)}")
        }
        return parts.joinToString("|").take(120)
    }

    fun decodeSeriesCoverMetadata(coverKey: String?): DecodedCoverMetadata {
        if (coverKey.isNullOrBlank()) return DecodedCoverMetadata()
        val segments = coverKey.split("|")
        val token = segments.firstOrNull().orEmpty()
        var releaseYear: Int? = null
        var viewsCount: Long? = null
        var secondaryCategory: DramaCategory? = null
        var ageRating: String? = null
        for (seg in segments.drop(1)) {
            val eqIdx = seg.indexOf('=')
            if (eqIdx <= 0) continue
            val k = seg.substring(0, eqIdx).trim()
            val v = seg.substring(eqIdx + 1).trim()
            when (k) {
                "yr" -> releaseYear = v.toIntOrNull()?.takeIf { it in 1950..2100 }
                "vw" -> viewsCount = v.toLongOrNull()?.takeIf { it >= 0L }
                "sec" -> secondaryCategory = DramaCategory.entries.find {
                    it.firestoreKey.equals(v, ignoreCase = true)
                }
                "age" -> ageRating = v.takeIf { it.isNotEmpty() }
            }
        }
        return DecodedCoverMetadata(
            coverToken = token,
            releaseYear = releaseYear,
            viewsCount = viewsCount,
            secondaryCategory = secondaryCategory,
            ageRating = ageRating
        )
    }

    fun resolveCoverResIdFromKey(coverKey: String?, seriesId: String? = null): Int {
        val key = "${coverKey.orEmpty()} ${seriesId.orEmpty()}".lowercase()
        return when {
            key.contains("desert_falcon") || key.contains("falcon") ->
                R.drawable.img_series_desert_falcon_1794480596541
            key.contains("cairo_nights") || key.contains("nights") ->
                R.drawable.img_series_cairo_nights_1794480598220
            key.contains("coffee_chaos") || key.contains("coffee") ->
                R.drawable.img_series_coffee_chaos_1794480599130
            key.contains("golden_mirage") || key.contains("mirage") ->
                R.drawable.img_series_golden_mirage
            key.contains("midnight_code") || key.contains("code") ->
                R.drawable.img_series_midnight_code
            else -> R.drawable.img_series_crimson_shadow_1794480595493
        }
    }

    private val inMemoryFirestoreLock = Any()
    private val inMemorySeriesDocs = LinkedHashMap<String, Map<String, Any>>()
    private val inMemoryEpisodeDocs = LinkedHashMap<String, LinkedHashMap<String, Map<String, Any>>>()
    private val inMemoryEpisodeStatsDocs = LinkedHashMap<String, Map<String, Any>>()
    private val inMemorySeriesRightsDocs = LinkedHashMap<String, Map<String, Any>>()
    private val inMemoryAdminDocs = LinkedHashMap<String, Map<String, Any>>()
    private val inMemoryManagedUsersDocs = LinkedHashMap<String, Map<String, Any>>()
    private val inMemoryUserLikesDocs = LinkedHashMap<String, LinkedHashMap<String, Map<String, Any>>>()
    private val inMemoryUserWatchHistoryDocs = LinkedHashMap<String, LinkedHashMap<String, Map<String, Any>>>()
    private val inMemoryUserFavoritesDocs = LinkedHashMap<String, LinkedHashMap<String, Map<String, Any>>>()
    private val inMemoryRewardWalletsDocs = LinkedHashMap<String, Map<String, Any>>()
    private val inMemoryRewardClaimsDocs = LinkedHashMap<String, Map<String, Any>>()
    private val inMemoryRewardLedgerDocs = LinkedHashMap<String, Map<String, Any>>()
    private val inMemoryRewardProgressDocs = LinkedHashMap<String, Map<String, Any>>()
    private val inMemoryRewardRedemptionsDocs = LinkedHashMap<String, Map<String, Any>>()
    private val inMemoryRewardMissionsDocs = LinkedHashMap<String, Map<String, Any>>()
    private var inMemoryRewardGlobalConfigDoc: Map<String, Any>? = null
    private val inMemoryEpisodeCommentDocs = LinkedHashMap<String, LinkedHashMap<String, Map<String, Any>>>()
    private var inMemoryOwnerGuardDoc: Map<String, Any>? = null
    private var inMemoryPublicStatusDoc: Map<String, Any>? = null
    private var inMemoryAdminSettingsDoc: Map<String, Any>? = null

    private val dailyCheckInCallableInvocationsCounter = java.util.concurrent.atomic.AtomicInteger(0)
    private val directDailyCheckInFirestoreWritesCounter = java.util.concurrent.atomic.AtomicInteger(0)
    private val missionRewardCallableInvocationsCounter = java.util.concurrent.atomic.AtomicInteger(0)
    private val directMissionRewardFirestoreWritesCounter = java.util.concurrent.atomic.AtomicInteger(0)
    private val missionRewardCallablePayloadsHistory = java.util.concurrent.CopyOnWriteArrayList<Map<String, Any?>>()
    private val episodeUnlockCallableInvocationsCounter = java.util.concurrent.atomic.AtomicInteger(0)
    private val episodeUnlockCallablePayloadsHistory = java.util.concurrent.CopyOnWriteArrayList<Map<String, Any?>>()

    @Volatile
    private var lastDailyCheckInCallablePayloadForTest: Map<String, Any?>? = null

    @Volatile
    private var lastMissionRewardCallablePayloadForTest: Map<String, Any?>? = null

    @Volatile
    private var lastEpisodeUnlockCallablePayloadForTest: Map<String, Any?>? = null

    @Volatile
    var customClaimDailyCheckInCallableProviderForTest: (suspend (Map<String, Any?>) -> Map<String, Any?>)? = null

    @Volatile
    var customClaimMissionRewardCallableProviderForTest: (suspend (Map<String, Any?>) -> Map<String, Any?>)? = null

    @Volatile
    var customUnlockEpisodeCallableProviderForTest: (suspend (Map<String, Any?>) -> Map<String, Any?>)? = null

    @Volatile
    var simulatedDailyCheckInCallableFailureForTest: Exception? = null

    @Volatile
    var simulatedMissionRewardCallableFailureForTest: Exception? = null

    @Volatile
    var simulatedUnlockEpisodeCallableFailureForTest: Exception? = null

    @Volatile
    var simulatedRewardRedemptionsReadFailureForTest: Exception? = null

    @Volatile
    var simulatedRewardConfigReadFailureForTest: Exception? = null

    @Volatile
    var simulatedAppConfigWriteFailureForTest: Exception? = null

    @Volatile
    var simulatedPublicStatusReadFailureForTest: Exception? = null

    @Volatile
    var simulatedAdminSettingsReadFailureForTest: Exception? = null

    @Volatile
    var simulatedLikeDocWriteFailureForTest: Exception? = null

    @Volatile
    var simulatedEpisodeStatsWriteFailureForTest: Exception? = null

    @Volatile
    var simulatedLikeOperationDelayMsForTest: Long = 0L

    @Volatile
    var simulatedRewardWalletReadFailureForTest: Exception? = null

    @Volatile
    var simulatedRewardWalletWriteFailureForTest: Exception? = null

    @Volatile
    var simulatedRewardClaimWriteFailureForTest: Exception? = null

    @Volatile
    var simulatedRewardClaimOperationDelayMsForTest: Long = 0L

    @Volatile
    var simulatedRewardClaimCommitInterceptorForTest: (() -> Exception?)? = null

    @Volatile
    var simulatedRewardWalletReadDelayMsForTest: Long = 0L

    @Volatile
    var simulatedFavoriteWriteDelayMsForTest: Long = 0L

    @Volatile
    var simulatedFavoriteWriteFailureForTest: Exception? = null

    @Volatile
    var simulatedFavoritesReadFailureForTest: Exception? = null

    @Volatile
    var simulatedSignOutCompletionDelayMsForTest: Long = 0L

    @Volatile
    var simulatedCommentWriteFailureForTest: Exception? = null

    @Volatile
    var simulatedCommentReadFailureForTest: Exception? = null

    @Volatile
    var simulatedCommentDeleteFailureForTest: Exception? = null

    @Volatile
    var simulatedCommentOperationDelayMsForTest: Long = 0L

    @Volatile
    var simulatedPublishFailAfterEpisodeStepsForTest: Int? = null

    @Volatile
    var simulatedUnpublishFailAfterEpisodeStepsForTest: Int? = null

    @Volatile
    var simulatedBulkCommentDeleteFailAfterBatchesForTest: Int? = null

    @Volatile
    private var hasCompletedLegacyDemoPurgeInSession: Boolean = false

    fun resetLegacyDemoPurgeSessionCacheForTest() {
        hasCompletedLegacyDemoPurgeInSession = false
    }

    private val isRobolectricWithoutEmulatorEnv: Boolean
        get() = overrideFirestore == null &&
            (appContext == null || Build.FINGERPRINT == null || Build.FINGERPRINT.equals("robolectric", ignoreCase = true))

    private fun buildEpisodeCommentsStoreKey(seriesId: String, episodeId: String): String =
        "${seriesId.trim()}::${episodeId.trim()}"

    fun getStoredSeriesDocument(seriesId: String): Map<String, Any>? =
        synchronized(inMemoryFirestoreLock) {
            inMemorySeriesDocs[seriesId.trim()]?.toMap()
        }

    fun getStoredEpisodeDocument(seriesId: String, episodeId: String): Map<String, Any>? =
        synchronized(inMemoryFirestoreLock) {
            inMemoryEpisodeDocs[seriesId.trim()]?.get(episodeId.trim())?.toMap()
        }

    fun getStoredSeriesEpisodesDocuments(seriesId: String): List<Map<String, Any>> =
        synchronized(inMemoryFirestoreLock) {
            inMemoryEpisodeDocs[seriesId.trim()]?.values?.map { it.toMap() }.orEmpty()
        }

    fun getStoredEpisodeStatsDocument(episodeId: String): Map<String, Any>? =
        synchronized(inMemoryFirestoreLock) {
            inMemoryEpisodeStatsDocs[episodeId.trim()]?.toMap()
        }

    fun getStoredUserLikeDocument(userId: String, episodeId: String): Map<String, Any>? =
        synchronized(inMemoryFirestoreLock) {
            inMemoryUserLikesDocs[userId.trim()]?.get(episodeId.trim())?.toMap()
        }

    fun getStoredUserLikeDocuments(userId: String): Map<String, Map<String, Any>> =
        synchronized(inMemoryFirestoreLock) {
            inMemoryUserLikesDocs[userId.trim()]?.mapValues { (_, doc) -> doc.toMap() }.orEmpty()
        }

    fun getStoredUserWatchHistoryDocument(userId: String, episodeId: String): Map<String, Any>? =
        synchronized(inMemoryFirestoreLock) {
            inMemoryUserWatchHistoryDocs[userId.trim()]?.get(episodeId.trim())?.toMap()
        }

    fun getStoredUserWatchHistoryDocuments(userId: String): Map<String, Map<String, Any>> =
        synchronized(inMemoryFirestoreLock) {
            inMemoryUserWatchHistoryDocs[userId.trim()]?.mapValues { (_, doc) -> doc.toMap() }.orEmpty()
        }

    fun getStoredUserFavoriteDocument(userId: String, seriesId: String): Map<String, Any>? =
        synchronized(inMemoryFirestoreLock) {
            inMemoryUserFavoritesDocs[userId.trim()]?.get(seriesId.trim())?.toMap()
        }

    fun getStoredUserFavoriteDocuments(userId: String): Map<String, Map<String, Any>> =
        synchronized(inMemoryFirestoreLock) {
            inMemoryUserFavoritesDocs[userId.trim()]?.mapValues { (_, doc) -> doc.toMap() }.orEmpty()
        }

    fun getStoredRewardWalletDocument(userId: String): Map<String, Any>? =
        synchronized(inMemoryFirestoreLock) {
            inMemoryRewardWalletsDocs[userId.trim()]?.toMap()
        }

    fun getStoredRewardClaimDocument(claimId: String): Map<String, Any>? =
        synchronized(inMemoryFirestoreLock) {
            inMemoryRewardClaimsDocs[claimId.trim()]?.toMap()
        }

    fun getStoredRewardClaimDocumentsForUser(userId: String): Map<String, Map<String, Any>> =
        synchronized(inMemoryFirestoreLock) {
            val cleanUid = userId.trim()
            inMemoryRewardClaimsDocs.filterValues { (it["uid"] as? String)?.trim() == cleanUid }
                .mapValues { (_, doc) -> doc.toMap() }
        }

    fun getStoredRewardLedgerDocument(entryId: String): Map<String, Any>? =
        synchronized(inMemoryFirestoreLock) {
            inMemoryRewardLedgerDocs[entryId.trim()]?.toMap()
        }

    fun getStoredRewardProgressDocument(progressId: String): Map<String, Any>? =
        synchronized(inMemoryFirestoreLock) {
            inMemoryRewardProgressDocs[progressId.trim()]?.toMap()
        }

    fun getStoredRewardRedemptionDocument(redemptionId: String): Map<String, Any>? =
        synchronized(inMemoryFirestoreLock) {
            inMemoryRewardRedemptionsDocs[redemptionId.trim()]?.toMap()
        }

    fun getStoredRewardRedemptionDocumentsForUser(userId: String): Map<String, Map<String, Any>> =
        synchronized(inMemoryFirestoreLock) {
            val cleanUid = userId.trim()
            inMemoryRewardRedemptionsDocs.filterValues { (it["uid"] as? String)?.trim() == cleanUid }
                .mapValues { (_, doc) -> doc.toMap() }
        }

    fun getStoredRewardGlobalConfigDocument(): Map<String, Any>? =
        synchronized(inMemoryFirestoreLock) {
            inMemoryRewardGlobalConfigDoc?.toMap()
        }

    fun getDailyCheckInCallableInvocationsCountForTest(): Int =
        dailyCheckInCallableInvocationsCounter.get()

    fun getDirectDailyCheckInFirestoreWritesCountForTest(): Int =
        directDailyCheckInFirestoreWritesCounter.get()

    fun getLastDailyCheckInCallablePayloadForTest(): Map<String, Any?>? =
        lastDailyCheckInCallablePayloadForTest

    fun getMissionRewardCallableInvocationsCountForTest(): Int =
        missionRewardCallableInvocationsCounter.get()

    fun getDirectMissionRewardFirestoreWritesCountForTest(): Int =
        directMissionRewardFirestoreWritesCounter.get()

    fun getLastMissionRewardCallablePayloadForTest(): Map<String, Any?>? =
        lastMissionRewardCallablePayloadForTest

    fun getMissionRewardCallablePayloadsHistoryForTest(): List<Map<String, Any?>> =
        missionRewardCallablePayloadsHistory.toList()

    fun getEpisodeUnlockCallableInvocationsCountForTest(): Int =
        episodeUnlockCallableInvocationsCounter.get()

    fun getLastEpisodeUnlockCallablePayloadForTest(): Map<String, Any?>? =
        lastEpisodeUnlockCallablePayloadForTest

    fun getEpisodeUnlockCallablePayloadsHistoryForTest(): List<Map<String, Any?>> =
        episodeUnlockCallablePayloadsHistory.toList()

    fun getStoredEpisodeCommentDocument(seriesId: String, episodeId: String, commentId: String): Map<String, Any>? =
        synchronized(inMemoryFirestoreLock) {
            inMemoryEpisodeCommentDocs[buildEpisodeCommentsStoreKey(seriesId, episodeId)]
                ?.get(commentId.trim())
                ?.toMap()
        }

    fun getStoredEpisodeCommentDocuments(seriesId: String, episodeId: String): List<Map<String, Any>> =
        synchronized(inMemoryFirestoreLock) {
            inMemoryEpisodeCommentDocs[buildEpisodeCommentsStoreKey(seriesId, episodeId)]
                ?.values
                ?.map { it.toMap() }
                .orEmpty()
        }

    fun getStoredSeriesRightsDocument(seriesId: String): Map<String, Any>? =
        synchronized(inMemoryFirestoreLock) {
            inMemorySeriesRightsDocs[seriesId.trim()]?.toMap()
        }

    fun getStoredAdminDocument(uid: String): Map<String, Any>? =
        synchronized(inMemoryFirestoreLock) {
            inMemoryAdminDocs[uid.trim()]?.toMap()
        }

    fun getStoredManagedUserDocument(uid: String): Map<String, Any>? =
        synchronized(inMemoryFirestoreLock) {
            inMemoryManagedUsersDocs[uid.trim()]?.toMap()
        }

    fun getStoredOwnerGuardDocument(): Map<String, Any>? =
        synchronized(inMemoryFirestoreLock) {
            inMemoryOwnerGuardDoc?.toMap()
        }

    fun getStoredPublicStatusDocument(): Map<String, Any>? =
        synchronized(inMemoryFirestoreLock) {
            inMemoryPublicStatusDoc?.toMap()
        }

    fun getStoredAdminSettingsDocument(): Map<String, Any>? =
        synchronized(inMemoryFirestoreLock) {
            inMemoryAdminSettingsDoc?.toMap()
        }

    fun seedSeriesDocumentForTest(seriesId: String, fields: Map<String, Any>) {
        val cleanId = seriesId.trim()
        if (cleanId.isEmpty()) return
        synchronized(inMemoryFirestoreLock) {
            inMemorySeriesDocs[cleanId] = fields.toMap()
        }
    }

    fun seedEpisodeDocumentForTest(seriesId: String, episodeId: String, fields: Map<String, Any>) {
        val cleanSeriesId = seriesId.trim()
        val cleanEpId = episodeId.trim()
        if (cleanSeriesId.isEmpty() || cleanEpId.isEmpty()) return
        synchronized(inMemoryFirestoreLock) {
            val mapForSeries = inMemoryEpisodeDocs.getOrPut(cleanSeriesId) { LinkedHashMap() }
            mapForSeries[cleanEpId] = fields.toMap()
        }
    }

    fun seedEpisodeStatsDocumentForTest(episodeId: String, fields: Map<String, Any>?) {
        val cleanEpId = episodeId.trim()
        if (cleanEpId.isEmpty()) return
        synchronized(inMemoryFirestoreLock) {
            if (fields == null) {
                inMemoryEpisodeStatsDocs.remove(cleanEpId)
            } else {
                inMemoryEpisodeStatsDocs[cleanEpId] = fields.toMap()
            }
        }
    }

    fun seedUserLikeDocumentForTest(userId: String, episodeId: String, fields: Map<String, Any>?) {
        val cleanUid = userId.trim()
        val cleanEpId = episodeId.trim()
        if (cleanUid.isEmpty() || cleanEpId.isEmpty()) return
        synchronized(inMemoryFirestoreLock) {
            val userMap = inMemoryUserLikesDocs.getOrPut(cleanUid) { LinkedHashMap() }
            if (fields == null) {
                userMap.remove(cleanEpId)
            } else {
                userMap[cleanEpId] = fields.toMap()
            }
        }
    }

    fun seedUserWatchHistoryDocumentForTest(userId: String, episodeId: String, fields: Map<String, Any>?) {
        val cleanUid = userId.trim()
        val cleanEpId = episodeId.trim()
        if (cleanUid.isEmpty() || cleanEpId.isEmpty()) return
        synchronized(inMemoryFirestoreLock) {
            val userMap = inMemoryUserWatchHistoryDocs.getOrPut(cleanUid) { LinkedHashMap() }
            if (fields == null) {
                userMap.remove(cleanEpId)
            } else {
                userMap[cleanEpId] = fields.toMap()
            }
        }
    }

    fun seedUserFavoriteDocumentForTest(userId: String, seriesId: String, fields: Map<String, Any>?) {
        val cleanUid = userId.trim()
        val cleanSeriesId = seriesId.trim()
        if (cleanUid.isEmpty() || cleanSeriesId.isEmpty()) return
        synchronized(inMemoryFirestoreLock) {
            val userMap = inMemoryUserFavoritesDocs.getOrPut(cleanUid) { LinkedHashMap() }
            if (fields == null) {
                userMap.remove(cleanSeriesId)
            } else {
                userMap[cleanSeriesId] = fields.toMap()
            }
        }
    }

    fun seedRewardWalletDocumentForTest(userId: String, fields: Map<String, Any>?) {
        val cleanUid = userId.trim()
        if (cleanUid.isEmpty()) return
        synchronized(inMemoryFirestoreLock) {
            if (fields == null) {
                inMemoryRewardWalletsDocs.remove(cleanUid)
            } else {
                inMemoryRewardWalletsDocs[cleanUid] = fields.toMap()
            }
        }
    }

    fun seedRewardClaimDocumentForTest(claimId: String, fields: Map<String, Any>?) {
        val cleanClaimId = claimId.trim()
        if (cleanClaimId.isEmpty()) return
        synchronized(inMemoryFirestoreLock) {
            if (fields == null) {
                inMemoryRewardClaimsDocs.remove(cleanClaimId)
            } else {
                inMemoryRewardClaimsDocs[cleanClaimId] = fields.toMap()
            }
        }
    }

    fun seedRewardRedemptionDocumentForTest(redemptionId: String, fields: Map<String, Any>?) {
        val cleanRedemptionId = redemptionId.trim()
        if (cleanRedemptionId.isEmpty()) return
        synchronized(inMemoryFirestoreLock) {
            if (fields == null) {
                inMemoryRewardRedemptionsDocs.remove(cleanRedemptionId)
            } else {
                inMemoryRewardRedemptionsDocs[cleanRedemptionId] = fields.toMap()
            }
        }
    }

    fun seedRewardLedgerDocumentForTest(entryId: String, fields: Map<String, Any>?) {
        val cleanEntryId = entryId.trim()
        if (cleanEntryId.isEmpty()) return
        synchronized(inMemoryFirestoreLock) {
            if (fields == null) {
                inMemoryRewardLedgerDocs.remove(cleanEntryId)
            } else {
                inMemoryRewardLedgerDocs[cleanEntryId] = fields.toMap()
            }
        }
    }

    fun seedRewardGlobalConfigDocumentForTest(fields: Map<String, Any>?) {
        synchronized(inMemoryFirestoreLock) {
            inMemoryRewardGlobalConfigDoc = fields?.toMap()
        }
    }

    fun seedRewardMissionDocumentForTest(missionId: String, fields: Map<String, Any>?) {
        val cleanMissionId = missionId.trim()
        if (cleanMissionId.isEmpty()) return
        synchronized(inMemoryFirestoreLock) {
            if (fields == null) {
                inMemoryRewardMissionsDocs.remove(cleanMissionId)
            } else {
                inMemoryRewardMissionsDocs[cleanMissionId] = fields.toMap()
            }
        }
    }

    fun seedEpisodeCommentDocumentForTest(
        seriesId: String,
        episodeId: String,
        commentId: String,
        fields: Map<String, Any>?
    ) {
        val cleanSeriesId = seriesId.trim()
        val cleanEpId = episodeId.trim()
        val cleanCommentId = commentId.trim()
        if (cleanSeriesId.isEmpty() || cleanEpId.isEmpty() || cleanCommentId.isEmpty()) return
        synchronized(inMemoryFirestoreLock) {
            val key = buildEpisodeCommentsStoreKey(cleanSeriesId, episodeId)
            val commentsMap = inMemoryEpisodeCommentDocs.getOrPut(key) { LinkedHashMap() }
            if (fields == null) {
                commentsMap.remove(cleanCommentId)
            } else {
                commentsMap[cleanCommentId] = fields.toMap()
            }
        }
    }

    fun seedManagedUserDocumentForTest(uid: String, fields: Map<String, Any>?) {
        val cleanUid = uid.trim()
        if (cleanUid.isEmpty()) return
        synchronized(inMemoryFirestoreLock) {
            if (fields == null) {
                inMemoryManagedUsersDocs.remove(cleanUid)
            } else {
                inMemoryManagedUsersDocs[cleanUid] = fields.toMap()
            }
        }
    }

    fun seedSeriesRightsDocumentForTest(seriesId: String, fields: Map<String, Any>) {
        val cleanSeriesId = seriesId.trim()
        if (cleanSeriesId.isEmpty()) return
        synchronized(inMemoryFirestoreLock) {
            inMemorySeriesRightsDocs[cleanSeriesId] = fields.toMap()
        }
    }

    fun seedAdminDocumentForTest(uid: String, fields: Map<String, Any>?) {
        val cleanUid = uid.trim()
        if (cleanUid.isEmpty()) return
        synchronized(inMemoryFirestoreLock) {
            if (fields == null) {
                inMemoryAdminDocs.remove(cleanUid)
            } else {
                inMemoryAdminDocs[cleanUid] = fields.toMap()
            }
        }
    }

    fun seedOwnerGuardDocumentForTest(fields: Map<String, Any>?) {
        synchronized(inMemoryFirestoreLock) {
            inMemoryOwnerGuardDoc = fields?.toMap()
        }
        synchronized(adminVerificationStateLock) {
            cachedServerOwnerGuardDoc = null
            cachedServerOwnerGuardUid = null
        }
    }

    fun seedPublicStatusDocumentForTest(fields: Map<String, Any>?) {
        synchronized(inMemoryFirestoreLock) {
            inMemoryPublicStatusDoc = fields?.toMap()
        }
    }

    fun seedAdminSettingsDocumentForTest(fields: Map<String, Any>?) {
        synchronized(inMemoryFirestoreLock) {
            inMemoryAdminSettingsDoc = fields?.toMap()
        }
    }

    fun clearInMemoryFirestoreStoreForTest() {
        synchronized(inMemoryFirestoreLock) {
            inMemorySeriesDocs.clear()
            inMemoryEpisodeDocs.clear()
            inMemoryEpisodeStatsDocs.clear()
            inMemorySeriesRightsDocs.clear()
            inMemoryAdminDocs.clear()
            inMemoryManagedUsersDocs.clear()
            inMemoryUserLikesDocs.clear()
            inMemoryUserWatchHistoryDocs.clear()
            inMemoryUserFavoritesDocs.clear()
            inMemoryRewardWalletsDocs.clear()
            inMemoryRewardClaimsDocs.clear()
            inMemoryRewardLedgerDocs.clear()
            inMemoryRewardProgressDocs.clear()
            inMemoryRewardRedemptionsDocs.clear()
            inMemoryRewardMissionsDocs.clear()
            inMemoryRewardGlobalConfigDoc = null
            inMemoryEpisodeCommentDocs.clear()
            inMemoryOwnerGuardDoc = null
            inMemoryPublicStatusDoc = null
            inMemoryAdminSettingsDoc = null
            dailyCheckInCallableInvocationsCounter.set(0)
            directDailyCheckInFirestoreWritesCounter.set(0)
            missionRewardCallableInvocationsCounter.set(0)
            directMissionRewardFirestoreWritesCounter.set(0)
            missionRewardCallablePayloadsHistory.clear()
            episodeUnlockCallableInvocationsCounter.set(0)
            episodeUnlockCallablePayloadsHistory.clear()
            lastDailyCheckInCallablePayloadForTest = null
            lastMissionRewardCallablePayloadForTest = null
            lastEpisodeUnlockCallablePayloadForTest = null
            customClaimDailyCheckInCallableProviderForTest = null
            customClaimMissionRewardCallableProviderForTest = null
            customUnlockEpisodeCallableProviderForTest = null
            simulatedDailyCheckInCallableFailureForTest = null
            simulatedMissionRewardCallableFailureForTest = null
            simulatedUnlockEpisodeCallableFailureForTest = null
            simulatedRewardRedemptionsReadFailureForTest = null
            simulatedRewardConfigReadFailureForTest = null
            simulatedAppConfigWriteFailureForTest = null
            simulatedPublicStatusReadFailureForTest = null
            simulatedAdminSettingsReadFailureForTest = null
            simulatedLikeDocWriteFailureForTest = null
            simulatedEpisodeStatsWriteFailureForTest = null
            simulatedLikeOperationDelayMsForTest = 0L
            simulatedCommentWriteFailureForTest = null
            simulatedCommentReadFailureForTest = null
            simulatedCommentDeleteFailureForTest = null
            simulatedCommentOperationDelayMsForTest = 0L
            simulatedPublishFailAfterEpisodeStepsForTest = null
            simulatedUnpublishFailAfterEpisodeStepsForTest = null
            simulatedBulkCommentDeleteFailAfterBatchesForTest = null
            simulatedAdminVerificationDelayMsForTest = 0L
            simulatedOwnerGuardReadFailureForTest = null
            simulatedManagedUserWriteFailureForTest = null
            simulatedRewardWalletReadFailureForTest = null
            simulatedRewardWalletWriteFailureForTest = null
            simulatedRewardClaimWriteFailureForTest = null
            simulatedRewardClaimOperationDelayMsForTest = 0L
            simulatedRewardClaimCommitInterceptorForTest = null
            simulatedRewardWalletReadDelayMsForTest = 0L
            simulatedFavoriteWriteDelayMsForTest = 0L
            simulatedFavoriteWriteFailureForTest = null
            simulatedFavoritesReadFailureForTest = null
            simulatedSignOutCompletionDelayMsForTest = 0L
            cachedServerOwnerGuardDoc = null
            cachedServerOwnerGuardUid = null
        }
        clearCachedAdminData()
    }

    /**
     * Validates a general HTTPS URL against `isValidHttpsUrl(val)` in `firestore.rules`:
     * - Length 10..2048
     * - Must not contain `..` or `\`
     * - Must match `^https://[^\s]+$`
     */
    fun isValidHttpsUrl(url: String): Boolean {
        if (url.length !in 10..2048) return false
        if (url.contains("..") || url.contains("\\")) return false
        return HTTPS_URL_REGEX.matches(url)
    }

    /**
     * Validates a video stream URL against the exact `isValidTrustedVideoUrl(url)` rule in `firestore.rules`:
     * - Length 24..2048
     * - Must not contain `..`, `\`, or `@`
     * - Must match trusted Cloudinary or Firebase Storage HTTPS video URL pattern (.mp4, .m3u8, .mpd, .webm).
     */
    fun isValidTrustedVideoUrl(url: String): Boolean {
        if (url.length !in 24..2048) return false
        if (url.contains("..") || url.contains("\\") || url.contains("@")) return false
        return CLOUDINARY_TRUSTED_VIDEO_URL_REGEX.matches(url) ||
            FIREBASE_STORAGE_TRUSTED_VIDEO_URL_REGEX.matches(url)
    }

    private fun readIntegralLongExact(value: Any?): Long? {
        return when (value) {
            is Long -> value
            is Int -> value.toLong()
            is Short -> value.toLong()
            is Byte -> value.toLong()
            else -> null
        }
    }

    /**
     * Validates a `/series/{seriesId}` document map against `isValidSeriesCreate`,
     * `isValidSeriesStatusAndCounters`, `isValidSeriesDescriptiveMetadata`, and
     * `isSeriesRightsReadyForPublish` in `firestore.rules`.
     */
    fun validateSeriesDocAgainstRules(
        seriesId: String,
        data: Map<String, Any?>,
        rightsDocDataOverride: Map<String, Any?>? = null,
        evaluationTimeEpochMsOverride: Long? = null
    ): Result<Unit> {
        val cleanSeriesId = seriesId.trim()
        if (cleanSeriesId.isEmpty() || cleanSeriesId.length > 128) {
            return Result.failure(IllegalArgumentException("معرف المسلسل غير صالح"))
        }
        if (!data.keys.containsAll(REQUIRED_SERIES_KEYS)) {
            val missing = REQUIRED_SERIES_KEYS - data.keys
            return Result.failure(IllegalArgumentException("حقول إلزامية مفقودة في وثيقة المسلسل: $missing"))
        }
        if (!ALLOWED_SERIES_KEYS.containsAll(data.keys)) {
            val extra = data.keys - ALLOWED_SERIES_KEYS
            return Result.failure(IllegalArgumentException("حقول غير مسموحة في وثيقة المسلسل: $extra"))
        }
        if (data["seriesId"] != cleanSeriesId) {
            return Result.failure(IllegalArgumentException("حقل seriesId لا يطابق معرف الوثيقة"))
        }
        val title = data["title"] as? String
        if (title == null || title.isEmpty() || title.length > 120) {
            return Result.failure(IllegalArgumentException("عنوان المسلسل يجب أن يكون نصاً غير فارغ حتى 120 حرفاً"))
        }
        val description = data["description"] as? String
        if (description == null || description.isEmpty() || description.length > 2500) {
            return Result.failure(IllegalArgumentException("وصف المسلسل يجب أن يكون نصاً غير فارغ حتى 2500 حرف"))
        }
        val category = data["category"] as? String
        if (category == null || category !in ALLOWED_SERIES_CATEGORIES) {
            return Result.failure(IllegalArgumentException("تصنيف المسلسل غير مسموح في قواعد الأمان: $category"))
        }
        if ("secondaryCategory" in data && data["secondaryCategory"] != null) {
            val sec = data["secondaryCategory"] as? String
            if (sec == null || sec !in ALLOWED_SERIES_CATEGORIES) {
                return Result.failure(IllegalArgumentException("التصنيف الثانوي غير مسموح في قواعد الأمان: $sec"))
            }
        }
        if ("tagline" in data && data["tagline"] != null) {
            val tagline = data["tagline"] as? String
            if (tagline == null || tagline.length > 200) {
                return Result.failure(IllegalArgumentException("الشعار الترويجي (tagline) يتجاوز 200 حرف"))
            }
        }
        if ("coverKey" in data && data["coverKey"] != null) {
            val ck = data["coverKey"] as? String
            if (ck == null || ck.length > 120) {
                return Result.failure(IllegalArgumentException("مفتاح الغلاف (coverKey) يتجاوز 120 حرفاً"))
            }
        }
        if ("coverImageUrl" in data && data["coverImageUrl"] != null) {
            val coverUrl = data["coverImageUrl"] as? String
            if (coverUrl == null || (coverUrl.isNotEmpty() && !isValidHttpsUrl(coverUrl))) {
                return Result.failure(
                    IllegalArgumentException("رابط صورة الغلاف (coverImageUrl) غير متوافق مع isValidHttpsUrl في قواعد الأمان")
                )
            }
        }
        if ("rating" in data && data["rating"] != null) {
            val r = (data["rating"] as? Number)?.toDouble()
            if (r == null || r.isNaN() || r < 0.0 || r > 5.0) {
                return Result.failure(IllegalArgumentException("تقييم المسلسل يجب أن يكون بين 0.0 و 5.0"))
            }
        }
        if ("releaseYear" in data && data["releaseYear"] != null) {
            val yr = readIntegralLongExact(data["releaseYear"])
            if (yr == null || yr < 1950L || yr > 2100L) {
                return Result.failure(IllegalArgumentException("سنة الإصدار يجب أن تكون بين 1950 و 2100"))
            }
        }
        if ("cast" in data && data["cast"] != null) {
            val castList = data["cast"] as? List<*>
            if (castList == null || castList.size > 10 || !castList.all { it is String && it.length in 1..80 }) {
                return Result.failure(IllegalArgumentException("قائمة الممثلين غير متوافقة مع قواعد الأمان"))
            }
        }
        if ("director" in data && data["director"] != null) {
            val dir = data["director"] as? String
            if (dir == null || dir.length > 120) {
                return Result.failure(IllegalArgumentException("اسم المخرج يتجاوز 120 حرفاً"))
            }
        }
        if ("ageRating" in data && data["ageRating"] != null) {
            val age = data["ageRating"] as? String
            if (age == null || age.length > 20) {
                return Result.failure(IllegalArgumentException("التصنيف العمري يتجاوز 20 حرفاً"))
            }
        }
        if ("viewsCount" in data && data["viewsCount"] != null) {
            val vc = readIntegralLongExact(data["viewsCount"])
            if (vc == null || vc < 0L) {
                return Result.failure(IllegalArgumentException("عداد المشاهدات لا يمكن أن يكون سالباً"))
            }
        }
        if ("viewsCountLabel" in data && data["viewsCountLabel"] != null) {
            val vcl = data["viewsCountLabel"] as? String
            if (vcl == null || vcl.length > 60) {
                return Result.failure(IllegalArgumentException("نص المشاهدات يتجاوز 60 حرفاً"))
            }
        }
        if ("rightsHolder" in data && data["rightsHolder"] != null) {
            val holder = data["rightsHolder"] as? String
            if (holder == null || holder.length > 160) {
                return Result.failure(
                    IllegalArgumentException("حقل صاحب الحقوق (rightsHolder) يجب أن يكون نصاً لا يتجاوز 160 حرفاً")
                )
            }
        }
        if ("licenseType" in data && data["licenseType"] != null) {
            val lic = data["licenseType"] as? String
            if (lic == null || lic !in ALLOWED_LICENSE_TYPES) {
                return Result.failure(
                    IllegalArgumentException("نوع الترخيص (licenseType) غير مسموح في قواعد الأمان: $lic")
                )
            }
        }
        if (data["isFeatured"] !is Boolean || data["isExclusive"] !is Boolean) {
            return Result.failure(IllegalArgumentException("حقول isFeatured و isExclusive يجب أن تكون منطقية"))
        }
        val updatedAt = readIntegralLongExact(data["updatedAtEpochMs"])
        if (updatedAt == null || updatedAt < 0L) {
            return Result.failure(IllegalArgumentException("حقل updatedAtEpochMs غير صالح"))
        }
        if ("updatedByUid" in data) {
            val uid = data["updatedByUid"] as? String
            if (uid == null || uid.isEmpty() || uid.length > 128) {
                return Result.failure(IllegalArgumentException("حقل updatedByUid غير صالح"))
            }
        }
        val isPub = data["isPublished"] as? Boolean
            ?: return Result.failure(IllegalArgumentException("حقل isPublished مفقود أو غير صالح"))
        val pubStatus = data["publicationStatus"] as? String
            ?: return Result.failure(IllegalArgumentException("حقل publicationStatus مفقود أو غير صالح"))
        if (pubStatus !in ALLOWED_PUBLICATION_STATUSES) {
            return Result.failure(IllegalArgumentException("قيمة publicationStatus غير مسموحة: $pubStatus"))
        }
        val pubEligible = data["publicCatalogEligible"] as? Boolean
            ?: return Result.failure(IllegalArgumentException("حقل publicCatalogEligible مفقود أو غير صالح"))
        val rightsExpire = readIntegralLongExact(data["rightsExpireAtEpochMs"])
            ?: return Result.failure(IllegalArgumentException("حقل rightsExpireAtEpochMs مفقود أو غير صالح"))
        if (rightsExpire < 0L) {
            return Result.failure(IllegalArgumentException("حقل rightsExpireAtEpochMs لا يمكن أن يكون سالباً"))
        }
        val totalEps = readIntegralLongExact(data["totalEpisodesCount"])
            ?: return Result.failure(IllegalArgumentException("حقل totalEpisodesCount مفقود أو غير صالح"))
        val pubEps = readIntegralLongExact(data["publishedEpisodesCount"])
            ?: return Result.failure(IllegalArgumentException("حقل publishedEpisodesCount مفقود أو غير صالح"))
        val audEps = readIntegralLongExact(data["publishedToAudienceEpisodesCount"])
            ?: return Result.failure(IllegalArgumentException("حقل publishedToAudienceEpisodesCount مفقود أو غير صالح"))
        val lastBatch = readIntegralLongExact(data["lastPublishedBatchIndex"])
            ?: return Result.failure(IllegalArgumentException("حقل lastPublishedBatchIndex مفقود أو غير صالح"))
        val totalBatches = readIntegralLongExact(data["totalPublishBatches"])
            ?: return Result.failure(IllegalArgumentException("حقل totalPublishBatches مفقود أو غير صالح"))

        if (totalEps < 0L || totalEps > 5000L || pubEps < 0L || pubEps > totalEps || audEps < 0L || audEps > pubEps) {
            return Result.failure(
                IllegalArgumentException("عدادات الحلقات غير متسقة أو سالبة (total=$totalEps, published=$pubEps, audience=$audEps)")
            )
        }
        if (lastBatch < 0L || totalBatches < 0L || lastBatch > totalBatches) {
            return Result.failure(IllegalArgumentException("عدادات الدفعات غير متسقة أو سالبة"))
        }
        if ("lastMutatedEpisodeId" in data) {
            val lastEpId = data["lastMutatedEpisodeId"] as? String
            if (lastEpId == null || lastEpId.isEmpty() || lastEpId.length > 128) {
                return Result.failure(IllegalArgumentException("حقل lastMutatedEpisodeId غير صالح"))
            }
        }
        when (pubStatus) {
            "draft" -> {
                if (isPub || pubEligible || audEps != 0L || rightsExpire != 0L || lastBatch != 0L || totalBatches != 0L) {
                    return Result.failure(
                        IllegalArgumentException("انتهاك ثوابت حالة المسودة (draft) في وثيقة المسلسل (يجب أن يكون rightsExpireAtEpochMs == 0 وعدادات الجمهور 0)")
                    )
                }
            }
            "publishing" -> {
                if (isPub || pubEligible || pubEps < 1L || audEps < 1L || audEps > pubEps || rightsExpire != 0L || totalBatches < 1L || lastBatch < 1L || lastBatch > totalBatches) {
                    return Result.failure(IllegalArgumentException("انتهاك ثوابت حالة النشر الجاري (publishing)"))
                }
            }
            "published" -> {
                if (!isPub || !pubEligible || totalEps < 1L || pubEps < 1L || audEps != pubEps || totalBatches < 1L || lastBatch != totalBatches) {
                    return Result.failure(IllegalArgumentException("انتهاك ثوابت حالة المسلسل المنشور (published)"))
                }
                val seriesRightsHolder = data["rightsHolder"] as? String
                if (seriesRightsHolder == null || seriesRightsHolder.isEmpty() || seriesRightsHolder.length > 160) {
                    return Result.failure(
                        IllegalArgumentException("المسلسل المنشور يتطلب حقل rightsHolder صالحاً (1..160 حرفاً)")
                    )
                }
                val seriesLicenseType = data["licenseType"] as? String
                if (seriesLicenseType == null || seriesLicenseType !in ALLOWED_LICENSE_TYPES) {
                    return Result.failure(
                        IllegalArgumentException("المسلسل المنشور يتطلب حقل licenseType صالحاً ضمن القيم المعتمدة")
                    )
                }
                val rightsDoc = rightsDocDataOverride ?: getStoredSeriesRightsDocument(cleanSeriesId)
                    ?: return Result.failure(
                        IllegalArgumentException("رفض العملية: وثيقة حقوق الملكية (/series_rights/$cleanSeriesId) غير موجودة للمسلسل المنشور")
                    )
                val rightsDocHolder = rightsDoc["rightsHolder"] as? String
                if (rightsDocHolder != seriesRightsHolder) {
                    return Result.failure(
                        IllegalArgumentException("رفض العملية: عدم تطابق rightsHolder بين وثيقة المسلسل ($seriesRightsHolder) ووثيقة الحقوق ($rightsDocHolder)")
                    )
                }
                val rightsDocLicenseType = rightsDoc["licenseType"] as? String
                if (rightsDocLicenseType != seriesLicenseType) {
                    return Result.failure(
                        IllegalArgumentException("رفض العملية: عدم تطابق licenseType بين وثيقة المسلسل ($seriesLicenseType) ووثيقة الحقوق ($rightsDocLicenseType)")
                    )
                }
                val evalNowMs = evaluationTimeEpochMsOverride
                    ?: simulatedServerNowEpochMsOverride
                    ?: System.currentTimeMillis()
                if (rightsExpire <= evalNowMs) {
                    return Result.failure(
                        IllegalArgumentException("رفض العملية: حقوق بث المسلسل المنشور منتهية الصلاحية (rightsExpireAtEpochMs=$rightsExpire <= now=$evalNowMs)")
                    )
                }
                val expectedRightsExpire = if ("licenseExpiresAtEpochMs" in rightsDoc && rightsDoc["licenseExpiresAtEpochMs"] != null) {
                    readIntegralLongExact(rightsDoc["licenseExpiresAtEpochMs"])
                        ?: return Result.failure(
                            IllegalArgumentException("حقل licenseExpiresAtEpochMs في وثيقة الحقوق غير صالح")
                        )
                } else {
                    PERPETUAL_RIGHTS_EXPIRY_EPOCH_MS
                }
                if (rightsExpire != expectedRightsExpire) {
                    return Result.failure(
                        IllegalArgumentException(
                            "رفض العملية: عدم تطابق rightsExpireAtEpochMs ($rightsExpire) مع licenseExpiresAtEpochMs في وثيقة الحقوق ($expectedRightsExpire)"
                        )
                    )
                }
            }
            "unpublishing" -> {
                if (isPub || pubEligible || audEps >= pubEps || rightsExpire != 0L || lastBatch != 0L || totalBatches != 0L) {
                    return Result.failure(IllegalArgumentException("انتهاك ثوابت حالة سحب النشر (unpublishing)"))
                }
            }
        }
        return Result.success(Unit)
    }

    /**
     * Validates an episode document map against `isValidEpisodeSchema` in `firestore.rules`.
     */
    fun validateEpisodeDocAgainstRules(
        seriesId: String,
        episodeId: String,
        data: Map<String, Any?>
    ): Result<Unit> {
        val cleanSeriesId = seriesId.trim()
        val cleanEpisodeId = episodeId.trim()
        if (cleanSeriesId.isEmpty() || cleanSeriesId.length > 128 || cleanEpisodeId.isEmpty() || cleanEpisodeId.length > 128) {
            return Result.failure(IllegalArgumentException("معرف المسلسل أو الحلقة غير صالح"))
        }
        if (!data.keys.containsAll(REQUIRED_EPISODE_KEYS)) {
            val missing = REQUIRED_EPISODE_KEYS - data.keys
            return Result.failure(IllegalArgumentException("حقول إلزامية مفقودة في وثيقة الحلقة: $missing"))
        }
        if (!ALLOWED_EPISODE_KEYS.containsAll(data.keys)) {
            val extra = data.keys - ALLOWED_EPISODE_KEYS
            return Result.failure(IllegalArgumentException("حقول غير مسموحة في وثيقة الحلقة: $extra"))
        }
        if (data["episodeId"] != cleanEpisodeId || data["seriesId"] != cleanSeriesId) {
            return Result.failure(IllegalArgumentException("عدم تطابق episodeId أو seriesId مع مسار الوثيقة"))
        }
        val epNumber = readIntegralLongExact(data["episodeNumber"])
        if (epNumber == null || epNumber < 1L || epNumber > 5000L) {
            return Result.failure(IllegalArgumentException("رقم الحلقة يجب أن يكون بين 1 و 5000"))
        }
        val title = data["title"] as? String
        if (title == null || title.isEmpty() || title.length > 150) {
            return Result.failure(IllegalArgumentException("عنوان الحلقة يجب أن يكون بين 1 و 150 حرفاً"))
        }
        val synopsis = data["synopsis"] as? String
        if (synopsis == null || synopsis.length > 2500) {
            return Result.failure(IllegalArgumentException("ملخص الحلقة يتجاوز 2500 حرف"))
        }
        val durationLabel = data["durationLabel"] as? String
        if (durationLabel == null || durationLabel.isEmpty() || durationLabel.length > 20) {
            return Result.failure(IllegalArgumentException("مدة الحلقة النصية يجب أن تكون بين 1 و 20 حرفاً"))
        }
        val durationSec = readIntegralLongExact(data["durationSeconds"])
        if (durationSec == null || durationSec < 1L || durationSec > 14400L) {
            return Result.failure(IllegalArgumentException("مدة الحلقة بالثواني يجب أن تكون بين 1 و 14400"))
        }
        val videoUrl = data["videoUrl"] as? String
            ?: return Result.failure(IllegalArgumentException("حقل videoUrl يجب أن يكون نصاً"))
        val isPub = data["isPublished"] as? Boolean
            ?: return Result.failure(IllegalArgumentException("حقل isPublished يجب أن يكون منطقياً"))
        val seriesIsPub = data["seriesIsPublished"] as? Boolean
            ?: return Result.failure(IllegalArgumentException("حقل seriesIsPublished يجب أن يكون منطقياً"))
        if (seriesIsPub && !isPub) {
            return Result.failure(IllegalArgumentException("لا يمكن أن يكون seriesIsPublished=true عندما تكون الحلقة غير منشورة"))
        }
        val validVideoRule = (!isPub && videoUrl.isEmpty()) || isValidTrustedVideoUrl(videoUrl)
        if (!validVideoRule) {
            return Result.failure(
                IllegalArgumentException(
                    "رابط الفيديو غير متوافق مع قواعد الأمان: يجب أن يكون فارغاً لحلقة غير منشورة أو رابط فيديو مباشر موثوق من Cloudinary/Firebase Storage"
                )
            )
        }
        if (data["isLockedByDefault"] !is Boolean) {
            return Result.failure(IllegalArgumentException("حقل isLockedByDefault يجب أن يكون منطقياً"))
        }
        val unlockCoins = readIntegralLongExact(data["unlockCostCoins"])
        if (unlockCoins == null || unlockCoins < 0L || unlockCoins > 10000L) {
            return Result.failure(IllegalArgumentException("حقل unlockCostCoins يجب أن يكون بين 0 و 10000"))
        }
        val updatedAt = readIntegralLongExact(data["updatedAtEpochMs"])
        if (updatedAt == null || updatedAt < 0L) {
            return Result.failure(IllegalArgumentException("حقل updatedAtEpochMs غير صالح"))
        }
        if ("updatedByUid" in data) {
            val uid = data["updatedByUid"] as? String
            if (uid == null || uid.isEmpty() || uid.length > 128) {
                return Result.failure(IllegalArgumentException("حقل updatedByUid غير صالح"))
            }
        }
        return Result.success(Unit)
    }

    private fun buildValidatedDescriptiveSeriesFields(
        series: ShortSeries,
        coverKey: String,
        adminUid: String,
        nowMs: Long
    ): Result<Map<String, Any>> {
        val cleanSeriesId = series.id.trim()
        if (cleanSeriesId.isEmpty() || cleanSeriesId.length > 128) {
            return Result.failure(IllegalArgumentException("معرف المسلسل غير صالح"))
        }
        val cleanTitle = series.title.trim()
        if (cleanTitle.isEmpty() || cleanTitle.length > 120) {
            return Result.failure(IllegalArgumentException("عنوان المسلسل يجب أن يكون نصاً غير فارغ بين 1 و 120 حرفاً"))
        }
        val cleanDescription = series.description.trim()
        if (cleanDescription.isEmpty() || cleanDescription.length > 2500) {
            return Result.failure(IllegalArgumentException("وصف المسلسل يجب أن يكون نصاً غير فارغ بين 1 و 2500 حرف"))
        }
        val categoryKey = series.category.firestoreKey.trim().lowercase()
        if (categoryKey !in ALLOWED_SERIES_CATEGORIES) {
            return Result.failure(IllegalArgumentException("تصنيف المسلسل غير مسموح في قواعد الأمان: $categoryKey"))
        }
        val secondaryCategoryKey = series.secondaryCategory?.let { sec ->
            val key = sec.firestoreKey.trim().lowercase()
            if (key !in ALLOWED_SERIES_CATEGORIES) {
                return Result.failure(IllegalArgumentException("التصنيف الثانوي غير مسموح في قواعد الأمان: $key"))
            }
            key
        }
        if (series.rating.isNaN() || series.rating < 0.0 || series.rating > 5.0) {
            return Result.failure(IllegalArgumentException("تقييم المسلسل خارج النطاق المسموح (0.0..5.0): ${series.rating}"))
        }
        if (series.releaseYear != 0 && series.releaseYear !in 1950..2100) {
            return Result.failure(IllegalArgumentException("سنة الإصدار خارج النطاق المسموح (1950..2100): ${series.releaseYear}"))
        }
        if (series.viewsCount < 0L) {
            return Result.failure(IllegalArgumentException("عداد المشاهدات لا يمكن أن يكون سالباً: ${series.viewsCount}"))
        }
        val cleanTagline = series.tagline.trim()
        if (cleanTagline.length > 200) {
            return Result.failure(IllegalArgumentException("الشعار الترويجي يتجاوز 200 حرف"))
        }
        val cleanCoverKey = coverKey.trim().ifEmpty { encodeSeriesCoverKey(series) }
        if (cleanCoverKey.length > 120) {
            return Result.failure(IllegalArgumentException("مفتاح الغلاف يتجاوز 120 حرفاً"))
        }
        val cleanCoverImageUrl = series.coverImageUrl.trim()
        if (cleanCoverImageUrl.isNotEmpty() && !isValidHttpsUrl(cleanCoverImageUrl)) {
            return Result.failure(
                IllegalArgumentException("رابط صورة الغلاف (coverImageUrl) يجب أن يكون رابط HTTPS صالحاً وفق قواعد الأمان")
            )
        }
        val cleanCast = series.cast.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleanCast.size > 10 || cleanCast.any { it.length > 80 }) {
            return Result.failure(IllegalArgumentException("قائمة الممثلين تتجاوز الحدود المسموحة (حتى 10 أسماء، 80 حرفاً للاسم)"))
        }
        val cleanDirector = series.director.trim()
        if (cleanDirector.length > 120) {
            return Result.failure(IllegalArgumentException("اسم المخرج يتجاوز 120 حرفاً"))
        }
        val cleanAgeRating = series.ageRating.trim()
        if (cleanAgeRating.length > 20) {
            return Result.failure(IllegalArgumentException("التصنيف العمري يتجاوز 20 حرفاً"))
        }
        val cleanViewsCountLabel = series.viewsCountLabel.trim()
        if (cleanViewsCountLabel.length > 60) {
            return Result.failure(IllegalArgumentException("نص المشاهدات يتجاوز 60 حرفاً"))
        }

        val fields = LinkedHashMap<String, Any>()
        fields["seriesId"] = cleanSeriesId
        fields["title"] = cleanTitle
        fields["tagline"] = cleanTagline
        fields["description"] = cleanDescription
        fields["category"] = categoryKey
        if (secondaryCategoryKey != null) {
            fields["secondaryCategory"] = secondaryCategoryKey
        }
        fields["coverKey"] = cleanCoverKey
        fields["coverImageUrl"] = cleanCoverImageUrl
        fields["rating"] = series.rating
        if (series.releaseYear in 1950..2100) {
            fields["releaseYear"] = series.releaseYear.toLong()
        }
        fields["cast"] = cleanCast
        fields["director"] = cleanDirector
        fields["ageRating"] = cleanAgeRating
        fields["viewsCount"] = series.viewsCount
        fields["viewsCountLabel"] = cleanViewsCountLabel
        val cleanRightsHolder = series.rightsHolder.trim()
        if (cleanRightsHolder.isNotEmpty()) {
            if (cleanRightsHolder.length > 160) {
                return Result.failure(IllegalArgumentException("حقل صاحب الحقوق (rightsHolder) يتجاوز 160 حرفاً"))
            }
            fields["rightsHolder"] = cleanRightsHolder
        }
        val cleanLicenseType = series.licenseType.trim()
        if (cleanLicenseType.isNotEmpty()) {
            if (cleanLicenseType !in ALLOWED_LICENSE_TYPES) {
                return Result.failure(IllegalArgumentException("نوع الترخيص (licenseType) غير مسموح في قواعد الأمان: $cleanLicenseType"))
            }
            fields["licenseType"] = cleanLicenseType
        }
        fields["isFeatured"] = series.isFeatured
        fields["isExclusive"] = series.isExclusive
        fields["updatedAtEpochMs"] = nowMs
        fields["updatedByUid"] = adminUid
        return Result.success(fields)
    }

    /**
     * Creates or updates a drama series document in `/series/{seriesId}` in strict compliance with `firestore.rules`:
     * - On CREATE (`!exists`): initializes a safe draft (`publicationStatus = 'draft'`, `isPublished = false`,
     *   `publicCatalogEligible = false`, `rightsExpireAtEpochMs = 0L`, all episode/batch counters `= 0L`).
     *   Never auto-publishes a newly created series.
     * - On UPDATE (`exists`): only allowed when `publicationStatus in ['draft', 'published']`; updates descriptive
     *   metadata fields ONLY without overwriting or resetting publication status, rights fields, episode counters,
     *   or batch state. When `publicationStatus == 'published'`, strictly verifies `/series_rights/{seriesId}`
     *   existence, `rightsHolder` & `licenseType` parity, and `rightsExpireAtEpochMs` validity without auto-renewing rights.
     */
    suspend fun adminUpsertSeriesInFirestore(
        series: ShortSeries,
        coverKey: String = encodeSeriesCoverKey(series)
    ): Result<Unit> {
        val adminUid = requireVerifiedAdminUid().getOrElse { return Result.failure(it) }
        val cleanSeriesId = series.id.trim()
        val evalNowMs = simulatedServerNowEpochMsOverride
            ?: System.currentTimeMillis().coerceAtLeast(1L)
        val descriptiveFields = buildValidatedDescriptiveSeriesFields(
            series = series,
            coverKey = coverKey,
            adminUid = adminUid,
            nowMs = evalNowMs
        ).getOrElse { return Result.failure(it) }

        if (isRobolectricWithoutEmulatorEnv) {
            return synchronized(inMemoryFirestoreLock) {
                val existingDoc = inMemorySeriesDocs[cleanSeriesId]
                if (existingDoc == null) {
                    val createPayload = LinkedHashMap<String, Any>(descriptiveFields).apply {
                        put("isPublished", false)
                        put("publicationStatus", "draft")
                        put("publicCatalogEligible", false)
                        put("rightsExpireAtEpochMs", 0L)
                        put("publishedEpisodesCount", 0L)
                        put("totalEpisodesCount", 0L)
                        put("publishedToAudienceEpisodesCount", 0L)
                        put("lastPublishedBatchIndex", 0L)
                        put("totalPublishBatches", 0L)
                    }
                    validateSeriesDocAgainstRules(
                        seriesId = cleanSeriesId,
                        data = createPayload,
                        evaluationTimeEpochMsOverride = evalNowMs
                    ).getOrElse {
                        return@synchronized Result.failure(it)
                    }
                    inMemorySeriesDocs[cleanSeriesId] = createPayload
                    Result.success(Unit)
                } else {
                    val existingStatus = (existingDoc["publicationStatus"] as? String)?.trim()
                    if (existingStatus !in setOf("draft", "published")) {
                        return@synchronized Result.failure(
                            IllegalStateException("لا تسمح قواعد Firestore بتحديث البيانات الوصفية للمسلسل أثناء حالة: $existingStatus")
                        )
                    }
                    val storedRightsDoc = inMemorySeriesRightsDocs[cleanSeriesId]
                    validateSeriesDocAgainstRules(
                        seriesId = cleanSeriesId,
                        data = existingDoc,
                        rightsDocDataOverride = storedRightsDoc,
                        evaluationTimeEpochMsOverride = evalNowMs
                    ).getOrElse {
                        return@synchronized Result.failure(it)
                    }
                    val mergedDoc = LinkedHashMap<String, Any>(existingDoc)
                    if (!descriptiveFields.containsKey("secondaryCategory")) {
                        mergedDoc.remove("secondaryCategory")
                    }
                    if (!descriptiveFields.containsKey("releaseYear")) {
                        mergedDoc.remove("releaseYear")
                    }
                    mergedDoc.putAll(descriptiveFields)
                    validateSeriesDocAgainstRules(
                        seriesId = cleanSeriesId,
                        data = mergedDoc,
                        rightsDocDataOverride = storedRightsDoc,
                        evaluationTimeEpochMsOverride = evalNowMs
                    ).getOrElse {
                        return@synchronized Result.failure(it)
                    }
                    inMemorySeriesDocs[cleanSeriesId] = mergedDoc
                    Result.success(Unit)
                }
            }
        }

        val db = firestoreOrNull
            ?: return Result.failure(IllegalStateException("Cloud Firestore غير مهيأ"))
        val docRef = db.collection("series").document(cleanSeriesId)

        return try {
            val existingSnap = docRef.get().await()
            if (!existingSnap.exists()) {
                val createPayload = LinkedHashMap<String, Any>(descriptiveFields).apply {
                    put("isPublished", false)
                    put("publicationStatus", "draft")
                    put("publicCatalogEligible", false)
                    put("rightsExpireAtEpochMs", 0L)
                    put("publishedEpisodesCount", 0L)
                    put("totalEpisodesCount", 0L)
                    put("publishedToAudienceEpisodesCount", 0L)
                    put("lastPublishedBatchIndex", 0L)
                    put("totalPublishBatches", 0L)
                }
                validateSeriesDocAgainstRules(
                    seriesId = cleanSeriesId,
                    data = createPayload,
                    evaluationTimeEpochMsOverride = evalNowMs
                ).getOrElse {
                    return Result.failure(it)
                }
                docRef.set(createPayload).await()
                Result.success(Unit)
            } else {
                val existingData = existingSnap.data.orEmpty()
                val existingStatus = (existingData["publicationStatus"] as? String)?.trim()
                if (existingStatus !in setOf("draft", "published")) {
                    return Result.failure(
                        IllegalStateException("لا تسمح قواعد Firestore بتحديث البيانات الوصفية للمسلسل أثناء حالة: $existingStatus")
                    )
                }
                val rightsDocData: Map<String, Any?>? = if (existingStatus == "published") {
                    val rightsSnap = db.collection("series_rights").document(cleanSeriesId).get().await()
                    if (!rightsSnap.exists()) null else rightsSnap.data.orEmpty()
                } else {
                    null
                }
                validateSeriesDocAgainstRules(
                    seriesId = cleanSeriesId,
                    data = existingData,
                    rightsDocDataOverride = rightsDocData,
                    evaluationTimeEpochMsOverride = evalNowMs
                ).getOrElse {
                    return Result.failure(it)
                }
                val mergedPreview = LinkedHashMap<String, Any?>()
                mergedPreview.putAll(existingData)
                if (!descriptiveFields.containsKey("secondaryCategory")) {
                    mergedPreview.remove("secondaryCategory")
                }
                if (!descriptiveFields.containsKey("releaseYear")) {
                    mergedPreview.remove("releaseYear")
                }
                mergedPreview.putAll(descriptiveFields)
                validateSeriesDocAgainstRules(
                    seriesId = cleanSeriesId,
                    data = mergedPreview,
                    rightsDocDataOverride = rightsDocData,
                    evaluationTimeEpochMsOverride = evalNowMs
                ).getOrElse {
                    return Result.failure(it)
                }

                val firestoreUpdateMap = LinkedHashMap<String, Any>(descriptiveFields)
                if (!descriptiveFields.containsKey("secondaryCategory") && existingData.containsKey("secondaryCategory")) {
                    firestoreUpdateMap["secondaryCategory"] = com.google.firebase.firestore.FieldValue.delete()
                }
                if (!descriptiveFields.containsKey("releaseYear") && existingData.containsKey("releaseYear")) {
                    firestoreUpdateMap["releaseYear"] = com.google.firebase.firestore.FieldValue.delete()
                }
                docRef.update(firestoreUpdateMap).await()
                Result.success(Unit)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    /**
     * Uploads a series cover poster image selected from the device using an unsigned Cloudinary
     * upload preset (`https://api.cloudinary.com/v1_1/{cloudName}/image/upload`) without embedding
     * any private API Secret in the APK, or delegates to [customPosterImageUploadHandler] when configured.
     *
     * Security & integrity invariants:
     * - Requires a Firebase-verified Admin caller ([requireVerifiedAdminUid]).
     * - Validates that the returned URL satisfies [isValidHttpsUrl] (`https://...`, length 10..2048,
     *   no `..` or `\`) before confirming success.
     * - Never fabricates a fake or placeholder URL if the upload fails.
     */
    suspend fun uploadSeriesPosterImageToCloud(
        localImageUri: String,
        seriesIdHint: String = "series_poster",
        cloudinaryCloudName: String = DEFAULT_CLOUDINARY_CLOUD_NAME,
        unsignedUploadPreset: String = DEFAULT_CLOUDINARY_UNSIGNED_POSTER_PRESET
    ): Result<String> {
        requireVerifiedAdminUid().getOrElse { return Result.failure(it) }
        val cleanUri = localImageUri.trim()
        if (cleanUri.isEmpty()) {
            return Result.failure(IllegalArgumentException("يرجى اختيار صورة غلاف صالحة أولاً"))
        }

        // If the admin passed an already-uploaded valid HTTPS image URL, validate and return it directly.
        if (cleanUri.startsWith("https://", ignoreCase = true)) {
            return if (isValidHttpsUrl(cleanUri)) {
                Result.success(cleanUri)
            } else {
                Result.failure(IllegalArgumentException("رابط صورة الغلاف غير متوافق مع معايير HTTPS الآمنة"))
            }
        }

        val customHandler = customPosterImageUploadHandler
        if (customHandler != null) {
            return try {
                val customRes = customHandler(cleanUri, seriesIdHint.trim().ifEmpty { "series_poster" })
                customRes.fold(
                    onSuccess = { uploadedUrl ->
                        val cleanUploaded = uploadedUrl.trim()
                        if (!isValidHttpsUrl(cleanUploaded)) {
                            Result.failure(
                                IllegalArgumentException("الرابط الناتج عن رفع الغلاف ليس رابط HTTPS صالحاً")
                            )
                        } else {
                            Result.success(cleanUploaded)
                        }
                    },
                    onFailure = { err -> Result.failure(err) }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

        if (isRobolectricWithoutEmulatorEnv) {
            return Result.failure(
                IllegalStateException("خدمة رفع الصور السحابية غير مهيأة في بيئة الاختبار بدون customPosterImageUploadHandler")
            )
        }

        val ctx = appContext
            ?: return Result.failure(IllegalStateException("سياق التطبيق غير متاح لقراءة ملف الصورة المختارة"))
        val cleanCloudName = cloudinaryCloudName.trim()
        val cleanPreset = unsignedUploadPreset.trim()
        if (cleanCloudName.isEmpty() || cleanPreset.isEmpty()) {
            return Result.failure(IllegalStateException("إعدادات رفع الصور السحابية (Cloudinary Unsigned Preset) غير مكتملة"))
        }

        return withContext(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val parsedUri = android.net.Uri.parse(cleanUri)
                val imageBytes = ctx.contentResolver.openInputStream(parsedUri)?.use { input ->
                    input.readBytes()
                } ?: return@withContext Result.failure(
                    IllegalArgumentException("تعذر قراءة بيانات الصورة المختارة من الجهاز")
                )
                if (imageBytes.isEmpty()) {
                    return@withContext Result.failure(
                        IllegalArgumentException("ملف الصورة المختار فارغ")
                    )
                }
                if (imageBytes.size > MAX_POSTER_IMAGE_BYTES) {
                    return@withContext Result.failure(
                        IllegalArgumentException("حجم صورة الغلاف يتجاوز الحد المسموح (8 ميجابايت)")
                    )
                }

                val boundary = "----DramaPlusPosterBoundary${UUID.randomUUID().toString().replace("-", "")}"
                val endpointUrl = java.net.URL("https://api.cloudinary.com/v1_1/$cleanCloudName/image/upload")
                val connection = (endpointUrl.openConnection() as java.net.HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    doInput = true
                    connectTimeout = 15_000
                    readTimeout = 25_000
                    setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                }

                val safePublicIdPrefix = seriesIdHint.trim()
                    .replace(Regex("[^A-Za-z0-9_-]"), "_")
                    .take(48)
                    .ifEmpty { "series_poster" }

                java.io.DataOutputStream(connection.outputStream).use { out ->
                    fun writeFormField(name: String, value: String) {
                        out.writeBytes("--$boundary\r\n")
                        out.writeBytes("Content-Disposition: form-data; name=\"$name\"\r\n\r\n")
                        out.write(value.toByteArray(Charsets.UTF_8))
                        out.writeBytes("\r\n")
                    }

                    writeFormField("upload_preset", cleanPreset)
                    writeFormField("folder", "drama_plus/posters")
                    writeFormField("public_id", "${safePublicIdPrefix}_${System.currentTimeMillis()}")

                    out.writeBytes("--$boundary\r\n")
                    out.writeBytes(
                        "Content-Disposition: form-data; name=\"file\"; filename=\"poster.jpg\"\r\n"
                    )
                    out.writeBytes("Content-Type: image/jpeg\r\n\r\n")
                    out.write(imageBytes)
                    out.writeBytes("\r\n")
                    out.writeBytes("--$boundary--\r\n")
                    out.flush()
                }

                val statusCode = connection.responseCode
                val responseStream = if (statusCode in 200..299) {
                    connection.inputStream
                } else {
                    connection.errorStream
                }
                val responseBody = responseStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                connection.disconnect()

                if (statusCode !in 200..299) {
                    return@withContext Result.failure(
                        IllegalStateException("تعذر رفع صورة الغلاف إلى السحابة (HTTP $statusCode)")
                    )
                }

                val secureUrl = Regex(""""secure_url"\s*:\s*"([^"]+)"""")
                    .find(responseBody)
                    ?.groupValues
                    ?.getOrNull(1)
                    ?.replace("\\/", "/")
                    ?.trim()
                    .orEmpty()

                if (!isValidHttpsUrl(secureUrl)) {
                    return@withContext Result.failure(
                        IllegalStateException("لم يُرجع خادم الرفع رابط HTTPS صالحاً لصورة الغلاف")
                    )
                }
                Result.success(secureUrl)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(
                    IllegalStateException("فشل رفع صورة الغلاف: ${e.message ?: "خطأ في الاتصال"}")
                )
            }
        }
    }

    /**
     * Validates a `/series_rights/{seriesId}` document map against `isValidSeriesRightsSchema`
     * in `firestore.rules` (lines 568–593).
     */
    fun validateSeriesRightsDocAgainstRules(
        seriesId: String,
        expectedVerifiedByUid: String?,
        data: Map<String, Any?>
    ): Result<Unit> {
        val cleanSeriesId = seriesId.trim()
        if (cleanSeriesId.isEmpty() || cleanSeriesId.length > 128) {
            return Result.failure(IllegalArgumentException("معرف المسلسل غير صالح في وثيقة الحقوق"))
        }
        if (!data.keys.containsAll(REQUIRED_SERIES_RIGHTS_KEYS)) {
            val missing = REQUIRED_SERIES_RIGHTS_KEYS - data.keys
            return Result.failure(IllegalArgumentException("حقول إلزامية مفقودة في وثيقة الحقوق: $missing"))
        }
        if (!ALLOWED_SERIES_RIGHTS_KEYS.containsAll(data.keys)) {
            val extra = data.keys - ALLOWED_SERIES_RIGHTS_KEYS
            return Result.failure(IllegalArgumentException("حقول غير مسموحة في وثيقة الحقوق: $extra"))
        }
        if (data["seriesId"] != cleanSeriesId) {
            return Result.failure(IllegalArgumentException("عدم تطابق seriesId مع معرف وثيقة الحقوق"))
        }
        val holder = data["rightsHolder"] as? String
        if (holder == null || holder.isEmpty() || holder.length > 160) {
            return Result.failure(IllegalArgumentException("حقل rightsHolder يجب أن يكون نصاً بين 1 و 160 حرفاً"))
        }
        val licType = data["licenseType"] as? String
        if (licType == null || licType !in ALLOWED_LICENSE_TYPES) {
            return Result.failure(IllegalArgumentException("حقل licenseType غير مسموح في قواعد الأمان: $licType"))
        }
        val contractRef = data["contractReferenceNumber"] as? String
        if (contractRef == null || contractRef.isEmpty() || contractRef.length > 120) {
            return Result.failure(IllegalArgumentException("حقل contractReferenceNumber يجب أن يكون نصاً بين 1 و 120 حرفاً"))
        }
        val contractSummary = data["contractSummaryAndTerms"] as? String
        if (contractSummary == null || contractSummary.length !in 10..5000) {
            return Result.failure(IllegalArgumentException("حقل contractSummaryAndTerms يجب أن يكون نصاً بين 10 و 5000 حرف"))
        }
        if ("contractDocumentSha256" in data && data["contractDocumentSha256"] != null) {
            val sha = data["contractDocumentSha256"] as? String
            if (sha == null || sha.length != 64 || !SHA256_HEX_REGEX.matches(sha)) {
                return Result.failure(IllegalArgumentException("حقل contractDocumentSha256 يجب أن يكون بصمة SHA-256 سداسية عشرية من 64 حرفاً"))
            }
        }
        if ("licensorContactEmail" in data && data["licensorContactEmail"] != null) {
            val email = data["licensorContactEmail"] as? String
            if (email == null || email.length !in 3..254) {
                return Result.failure(IllegalArgumentException("حقل licensorContactEmail يجب أن يكون بين 3 و 254 حرفاً"))
            }
        }
        val regions = data["authorizedRegions"] as? String
        if (regions == null || regions.isEmpty() || regions.length > 120) {
            return Result.failure(IllegalArgumentException("حقل authorizedRegions يجب أن يكون نصاً بين 1 و 120 حرفاً"))
        }
        val validFrom = readIntegralLongExact(data["licenseValidFromEpochMs"])
        if (validFrom == null || validFrom < 0L) {
            return Result.failure(IllegalArgumentException("حقل licenseValidFromEpochMs يجب أن يكون عدداً صحيحاً غير سالب"))
        }
        if ("licenseExpiresAtEpochMs" in data && data["licenseExpiresAtEpochMs"] != null) {
            val expiresAt = readIntegralLongExact(data["licenseExpiresAtEpochMs"])
            if (expiresAt == null || expiresAt <= validFrom) {
                return Result.failure(
                    IllegalArgumentException("حقل licenseExpiresAtEpochMs ($expiresAt) يجب أن يكون أكبر من licenseValidFromEpochMs ($validFrom)")
                )
            }
        }
        val verifiedByUid = data["verifiedByUid"] as? String
        if (verifiedByUid.isNullOrEmpty() || (expectedVerifiedByUid != null && verifiedByUid != expectedVerifiedByUid)) {
            return Result.failure(IllegalArgumentException("حقل verifiedByUid لا يطابق معرف المالك الرئيسي المصادق"))
        }
        if ("internalNotes" in data && data["internalNotes"] != null) {
            val notes = data["internalNotes"] as? String
            if (notes == null || notes.length > 1000) {
                return Result.failure(IllegalArgumentException("حقل internalNotes يتجاوز 1000 حرف"))
            }
        }
        val updatedAt = readIntegralLongExact(data["updatedAtEpochMs"])
        if (updatedAt == null || updatedAt < 0L) {
            return Result.failure(IllegalArgumentException("حقل updatedAtEpochMs غير صالح في وثيقة الحقوق"))
        }
        return Result.success(Unit)
    }

    private fun buildValidatedSeriesRightsPayload(
        rights: SeriesRightsConfig,
        primaryOwnerUid: String,
        nowMs: Long
    ): Result<Map<String, Any>> {
        val cleanSeriesId = rights.seriesId.trim()
        val payload = LinkedHashMap<String, Any>().apply {
            put("seriesId", cleanSeriesId)
            put("rightsHolder", rights.rightsHolder.trim())
            put("licenseType", rights.licenseType.trim())
            put("contractReferenceNumber", rights.contractReferenceNumber.trim())
            put("contractSummaryAndTerms", rights.contractSummaryAndTerms.trim())
            put("authorizedRegions", rights.authorizedRegions.trim())
            put("licenseValidFromEpochMs", rights.licenseValidFromEpochMs)
            rights.licenseExpiresAtEpochMs?.let { put("licenseExpiresAtEpochMs", it) }
            rights.contractDocumentSha256?.trim()?.takeIf { it.isNotEmpty() }?.let { put("contractDocumentSha256", it) }
            rights.licensorContactEmail?.trim()?.takeIf { it.isNotEmpty() }?.let { put("licensorContactEmail", it) }
            rights.internalNotes?.trim()?.takeIf { it.isNotEmpty() }?.let { put("internalNotes", it) }
            put("verifiedByUid", primaryOwnerUid)
            put("updatedAtEpochMs", nowMs)
        }
        validateSeriesRightsDocAgainstRules(
            seriesId = cleanSeriesId,
            expectedVerifiedByUid = primaryOwnerUid,
            data = payload
        ).getOrElse {
            return Result.failure(it)
        }
        return Result.success(payload)
    }

    /**
     * Creates or updates `/series_rights/{seriesId}` in Cloud Firestore (`isCallerPrimaryOwner()`).
     * Strictly requires the caller to be the verified Primary Owner and validates all contract & license fields
     * against `isValidSeriesRightsSchema` in `firestore.rules`.
     */
    suspend fun adminUpsertSeriesRightsInFirestore(rights: SeriesRightsConfig): Result<Unit> {
        val primaryOwnerUid = requireVerifiedPrimaryOwnerUid().getOrElse { return Result.failure(it) }
        val cleanSeriesId = rights.seriesId.trim()
        val nowMs = simulatedServerNowEpochMsOverride
            ?: System.currentTimeMillis().coerceAtLeast(1L)
        val payload = buildValidatedSeriesRightsPayload(rights, primaryOwnerUid, nowMs)
            .getOrElse { return Result.failure(it) }

        if (isRobolectricWithoutEmulatorEnv) {
            synchronized(inMemoryFirestoreLock) {
                inMemorySeriesRightsDocs[cleanSeriesId] = payload.toMap()
            }
            return Result.success(Unit)
        }

        val db = firestoreOrNull
            ?: return Result.failure(IllegalStateException("Cloud Firestore غير مهيأ"))
        val rightsRef = db.collection("series_rights").document(cleanSeriesId)
        return try {
            rightsRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, rightsRef.path)
            Result.failure(e)
        }
    }

    /**
     * Attempts to delete `/series_rights/{seriesId}` directly via Cloud Firestore (`isCallerPrimaryOwner()`).
     * Under `firestore.rules` (`!existsAfter(seriesDocPath(seriesId))`), standalone deletion of `/series_rights/{seriesId}`
     * is rejected by Firestore Security Rules whenever `/series/{seriesId}` still exists.
     */
    suspend fun adminDeleteSeriesRightsInFirestore(seriesId: String): Result<Unit> {
        requireVerifiedPrimaryOwnerUid().getOrElse { return Result.failure(it) }
        val cleanSeriesId = seriesId.trim()
        if (cleanSeriesId.isEmpty() || cleanSeriesId.length > 128) {
            return Result.failure(IllegalArgumentException("معرف المسلسل غير صالح لحذف وثيقة الحقوق"))
        }

        if (isRobolectricWithoutEmulatorEnv) {
            return synchronized(inMemoryFirestoreLock) {
                if (inMemorySeriesDocs.containsKey(cleanSeriesId)) {
                    return@synchronized Result.failure(
                        SecurityException("PERMISSION_DENIED: لا تسمح قواعد الأمان بحذف /series_rights/$cleanSeriesId طالما أن وثيقة المسلسل /series/$cleanSeriesId لا تزال موجودة")
                    )
                }
                inMemorySeriesRightsDocs.remove(cleanSeriesId)
                Result.success(Unit)
            }
        }

        val db = firestoreOrNull
            ?: return Result.failure(IllegalStateException("Cloud Firestore غير مهيأ"))
        val rightsRef = db.collection("series_rights").document(cleanSeriesId)
        return try {
            rightsRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, rightsRef.path)
            Result.failure(e)
        }
    }

    /**
     * Executes the multi-step Production Publication Lifecycle (`Draft → Publishing → Published`)
     * via the Firebase SDK in strict compliance with `/firestore.rules`:
     * 1. Requires the caller to be the verified Primary Owner (`isCallerPrimaryOwner()`).
     * 2. If [rights] is provided, creates/updates `/series_rights/{seriesId}` first; otherwise reads and validates
     *    the existing `/series_rights/{seriesId}` document from Cloud Firestore.
     * 3. Verifies that `/series/{seriesId}` exists, is in `draft` or `publishing` (for idempotent retry/resume),
     *    has `publishedEpisodesCount >= 1` matching the count of episodes with `isPublished == true`,
     *    that every `isPublished == true` episode satisfies `isValidEpisodeSchema` and `isValidTrustedVideoUrl`,
     *    and that the license is active (`effectiveRightsExpireAtMs > estimatedServerNowMs`).
     * 4. While `/series/{seriesId}` is in `draft`, if `series.rightsHolder != rightsDoc.rightsHolder` or
     *    `series.licenseType != rightsDoc.licenseType`, updates `rightsHolder` and `licenseType` on `/series/{seriesId}`
     *    via a dedicated descriptive metadata update (`Branch 3` in `firestore.rules`) before starting status transitions.
     * 5. Iterates through each episode where `isPublished == true && seriesIsPublished == false` (sorted by `episodeNumber` ascending)
     *    and commits an atomic `WriteBatch` per episode:
     *    - Episode update: `seriesIsPublished = true`, `updatedAtEpochMs`, `updatedByUid` (ONLY those 3 keys).
     *    - Parent series update: increments `publishedToAudienceEpisodesCount` by `+1`, sets `lastMutatedEpisodeId = epId`,
     *      `lastPublishedBatchIndex = newAudCount`, `totalPublishBatches = publishedEpisodesCount`:
     *      - Intermediate steps (`newAudCount < publishedEpisodesCount`): `publicationStatus = "publishing"`,
     *        `isPublished = false`, `publicCatalogEligible = false`, `rightsExpireAtEpochMs = 0L`.
     *      - Final step (`newAudCount == publishedEpisodesCount`): `publicationStatus = "published"`,
     *        `isPublished = true`, `publicCatalogEligible = true`, `rightsExpireAtEpochMs = effectiveRightsExpireAtMs`.
     * 6. Supports idempotent retry/resume from `publishing` without double-counting already activated episodes,
     *    including the `audDelta == 0` final seal step when all published episodes already have `seriesIsPublished == true`.
     */
    suspend fun adminPublishSeriesInFirestore(
        seriesId: String,
        rights: SeriesRightsConfig? = null
    ): Result<ShortSeries> {
        val primaryOwnerUid = requireVerifiedPrimaryOwnerUid().getOrElse { return Result.failure(it) }
        val cleanSeriesId = seriesId.trim()
        if (cleanSeriesId.isEmpty() || cleanSeriesId.length > 128) {
            return Result.failure(IllegalArgumentException("معرف المسلسل غير صالح للنشر"))
        }
        if (rights != null && rights.seriesId.trim() != cleanSeriesId) {
            return Result.failure(IllegalArgumentException("عدم تطابق seriesId بين طلب النشر ووثيقة الحقوق"))
        }

        if (rights != null) {
            adminUpsertSeriesRightsInFirestore(rights).getOrElse { return Result.failure(it) }
        }

        val estimatedServerNowMs = resolveEstimatedServerNowMs()

        if (isRobolectricWithoutEmulatorEnv) {
            val failAfterStep = simulatedPublishFailAfterEpisodeStepsForTest
            var executedStepsInThisCall = 0
            return synchronized(inMemoryFirestoreLock) {
                val rightsDoc = inMemorySeriesRightsDocs[cleanSeriesId]
                    ?: return@synchronized Result.failure(
                        IllegalStateException("رفض النشر: وثيقة حقوق الملكية (/series_rights/$cleanSeriesId) غير موجودة")
                    )
                validateSeriesRightsDocAgainstRules(
                    seriesId = cleanSeriesId,
                    expectedVerifiedByUid = null,
                    data = rightsDoc
                ).getOrElse { return@synchronized Result.failure(it) }

                val currentSeriesOrig = inMemorySeriesDocs[cleanSeriesId]
                    ?: return@synchronized Result.failure(
                        IllegalStateException("المسلسل ($cleanSeriesId) غير موجود في Firestore")
                    )
                val initialStatus = (currentSeriesOrig["publicationStatus"] as? String)?.trim()
                if (initialStatus == "published" &&
                    currentSeriesOrig["isPublished"] == true &&
                    currentSeriesOrig["publicCatalogEligible"] == true
                ) {
                    val eps = inMemoryEpisodeDocs[cleanSeriesId]?.values?.map {
                        RawFirestoreEpisodeRecord(
                            id = (it["episodeId"] as? String).orEmpty(),
                            seriesId = cleanSeriesId,
                            fields = it
                        )
                    }.orEmpty()
                    return@synchronized Result.success(
                        buildShortSeriesFromRawRecord(
                            seriesId = cleanSeriesId,
                            seriesFields = currentSeriesOrig,
                            allRemoteEpRecords = eps,
                            baseSeries = null,
                            requirePublishedEpisodesOnly = true
                        )
                    )
                }
                if (initialStatus !in setOf("draft", "publishing")) {
                    return@synchronized Result.failure(
                        IllegalStateException("لا يمكن بدء النشر من الحالة الحالية: $initialStatus")
                    )
                }

                val rightsHolder = (rightsDoc["rightsHolder"] as? String)?.trim().orEmpty()
                val licenseType = (rightsDoc["licenseType"] as? String)?.trim().orEmpty()
                val effectiveRightsExpireAtMs = if ("licenseExpiresAtEpochMs" in rightsDoc && rightsDoc["licenseExpiresAtEpochMs"] != null) {
                    readIntegralLongExact(rightsDoc["licenseExpiresAtEpochMs"])
                        ?: return@synchronized Result.failure(IllegalArgumentException("حقل licenseExpiresAtEpochMs غير صالح"))
                } else {
                    PERPETUAL_RIGHTS_EXPIRY_EPOCH_MS
                }
                if (effectiveRightsExpireAtMs <= estimatedServerNowMs) {
                    return@synchronized Result.failure(
                        IllegalStateException("رفض النشر: ترخيص حقوق الملكية منتهي الصلاحية ($effectiveRightsExpireAtMs <= $estimatedServerNowMs)")
                    )
                }

                val epMap = inMemoryEpisodeDocs[cleanSeriesId]
                val allEpDocs = epMap?.values?.toList().orEmpty()
                if (allEpDocs.isEmpty()) {
                    return@synchronized Result.failure(IllegalStateException("رفض النشر: لا توجد حلقات مسجلة تحت المسلسل ($cleanSeriesId)"))
                }
                val publishedEpDocs = allEpDocs.filter { it["isPublished"] == true }
                    .sortedBy { readIntegralLongExact(it["episodeNumber"]) ?: Long.MAX_VALUE }
                if (publishedEpDocs.isEmpty()) {
                    return@synchronized Result.failure(IllegalStateException("رفض النشر: لا توجد أي حلقة قابلة للنشر (isPublished=true)"))
                }
                for (epData in publishedEpDocs) {
                    val epId = (epData["episodeId"] as? String)?.trim().orEmpty()
                    validateEpisodeDocAgainstRules(cleanSeriesId, epId, epData).getOrElse {
                        return@synchronized Result.failure(it)
                    }
                    val vUrl = (epData["videoUrl"] as? String)?.trim().orEmpty()
                    if (!isValidTrustedVideoUrl(vUrl)) {
                        return@synchronized Result.failure(
                            IllegalArgumentException("رفض النشر: الحلقة ($epId) لا تملك رابط فيديو مباشر موثوق")
                        )
                    }
                }

                var currentSeries = LinkedHashMap<String, Any>(currentSeriesOrig)
                val pubEpsCount = readIntegralLongExact(currentSeries["publishedEpisodesCount"]) ?: -1L
                val totalEpsCount = readIntegralLongExact(currentSeries["totalEpisodesCount"]) ?: -1L
                if (pubEpsCount < 1L || pubEpsCount != publishedEpDocs.size.toLong() || totalEpsCount != allEpDocs.size.toLong()) {
                    return@synchronized Result.failure(
                        IllegalStateException(
                            "رفض النشر: عدم تطابق عدادات المسلسل الأب (total=$totalEpsCount/${allEpDocs.size}, published=$pubEpsCount/${publishedEpDocs.size})"
                        )
                    )
                }

                // Step A: Sync rightsHolder and licenseType while in draft
                val seriesHolder = (currentSeries["rightsHolder"] as? String)?.trim().orEmpty()
                val seriesLicense = (currentSeries["licenseType"] as? String)?.trim().orEmpty()
                if (seriesHolder != rightsHolder || seriesLicense != licenseType) {
                    if ((currentSeries["publicationStatus"] as? String)?.trim() != "draft") {
                        return@synchronized Result.failure(
                            IllegalStateException("رفض النشر: تعارض rightsHolder أو licenseType أثناء حالة غير مسودة يمنع إتمام النشر")
                        )
                    }
                    val stepNow = simulatedServerNowEpochMsOverride ?: System.currentTimeMillis().coerceAtLeast(1L)
                    currentSeries["rightsHolder"] = rightsHolder
                    currentSeries["licenseType"] = licenseType
                    currentSeries["updatedAtEpochMs"] = stepNow
                    currentSeries["updatedByUid"] = primaryOwnerUid
                    validateSeriesDocAgainstRules(
                        seriesId = cleanSeriesId,
                        data = currentSeries,
                        rightsDocDataOverride = rightsDoc,
                        evaluationTimeEpochMsOverride = estimatedServerNowMs
                    ).getOrElse { return@synchronized Result.failure(it) }
                    inMemorySeriesDocs[cleanSeriesId] = LinkedHashMap(currentSeries)
                }

                // Verify existing audience count matches episodes already having seriesIsPublished == true
                val alreadyActiveEps = publishedEpDocs.filter { it["seriesIsPublished"] == true }
                val pendingEps = publishedEpDocs.filter { it["seriesIsPublished"] != true }
                var currentAudCount = readIntegralLongExact(currentSeries["publishedToAudienceEpisodesCount"]) ?: 0L
                if (currentAudCount != alreadyActiveEps.size.toLong()) {
                    return@synchronized Result.failure(
                        IllegalStateException(
                            "عدم اتساق عداد الجمهور (publishedToAudienceEpisodesCount=$currentAudCount) مع الحلقات المفعلة فعلياً (${alreadyActiveEps.size})"
                        )
                    )
                }

                for (epDoc in pendingEps) {
                    if (failAfterStep != null && executedStepsInThisCall >= failAfterStep) {
                        return@synchronized Result.failure(
                            IllegalStateException("SIMULATED_MID_PUBLISH_FAILURE_AFTER_${executedStepsInThisCall}_STEPS")
                        )
                    }
                    val epId = (epDoc["episodeId"] as? String)?.trim().orEmpty()
                    val stepNow = simulatedServerNowEpochMsOverride ?: System.currentTimeMillis().coerceAtLeast(1L)
                    val newAudCount = currentAudCount + 1L
                    val isFinalStep = (newAudCount == pubEpsCount)

                    val updatedEp = LinkedHashMap<String, Any>(epDoc).apply {
                        put("seriesIsPublished", true)
                        put("updatedAtEpochMs", stepNow)
                        put("updatedByUid", primaryOwnerUid)
                    }
                    validateEpisodeDocAgainstRules(cleanSeriesId, epId, updatedEp).getOrElse {
                        return@synchronized Result.failure(it)
                    }

                    val updatedSeries = LinkedHashMap<String, Any>(currentSeries).apply {
                        put("publicationStatus", if (isFinalStep) "published" else "publishing")
                        put("isPublished", isFinalStep)
                        put("publicCatalogEligible", isFinalStep)
                        put("rightsExpireAtEpochMs", if (isFinalStep) effectiveRightsExpireAtMs else 0L)
                        put("publishedToAudienceEpisodesCount", newAudCount)
                        put("lastMutatedEpisodeId", epId)
                        put("lastPublishedBatchIndex", newAudCount)
                        put("totalPublishBatches", pubEpsCount)
                        put("updatedAtEpochMs", stepNow)
                        put("updatedByUid", primaryOwnerUid)
                    }
                    validateSeriesDocAgainstRules(
                        seriesId = cleanSeriesId,
                        data = updatedSeries,
                        rightsDocDataOverride = rightsDoc,
                        evaluationTimeEpochMsOverride = estimatedServerNowMs
                    ).getOrElse { return@synchronized Result.failure(it) }

                    epMap!![epId] = updatedEp
                    inMemorySeriesDocs[cleanSeriesId] = updatedSeries
                    currentSeries = updatedSeries
                    currentAudCount = newAudCount
                    executedStepsInThisCall++
                }

                // Idempotent final seal if all episodes were already active in 'publishing' state (audDelta == 0)
                if ((currentSeries["publicationStatus"] as? String)?.trim() == "publishing" &&
                    currentAudCount == pubEpsCount
                ) {
                    if (failAfterStep != null && executedStepsInThisCall >= failAfterStep) {
                        return@synchronized Result.failure(
                            IllegalStateException("SIMULATED_MID_PUBLISH_FAILURE_BEFORE_FINAL_SEAL")
                        )
                    }
                    val stepNow = simulatedServerNowEpochMsOverride ?: System.currentTimeMillis().coerceAtLeast(1L)
                    val sealedSeries = LinkedHashMap<String, Any>(currentSeries).apply {
                        put("publicationStatus", "published")
                        put("isPublished", true)
                        put("publicCatalogEligible", true)
                        put("rightsExpireAtEpochMs", effectiveRightsExpireAtMs)
                        put("publishedToAudienceEpisodesCount", pubEpsCount)
                        put("lastPublishedBatchIndex", pubEpsCount)
                        put("totalPublishBatches", pubEpsCount)
                        put("updatedAtEpochMs", stepNow)
                        put("updatedByUid", primaryOwnerUid)
                    }
                    validateSeriesDocAgainstRules(
                        seriesId = cleanSeriesId,
                        data = sealedSeries,
                        rightsDocDataOverride = rightsDoc,
                        evaluationTimeEpochMsOverride = estimatedServerNowMs
                    ).getOrElse { return@synchronized Result.failure(it) }
                    inMemorySeriesDocs[cleanSeriesId] = sealedSeries
                    currentSeries = sealedSeries
                }

                val finalEpRecords = inMemoryEpisodeDocs[cleanSeriesId]?.values?.map {
                    RawFirestoreEpisodeRecord(
                        id = (it["episodeId"] as? String).orEmpty(),
                        seriesId = cleanSeriesId,
                        fields = it
                    )
                }.orEmpty()
                val publishedModel = buildShortSeriesFromRawRecord(
                    seriesId = cleanSeriesId,
                    seriesFields = currentSeries,
                    allRemoteEpRecords = finalEpRecords,
                    baseSeries = null,
                    requirePublishedEpisodesOnly = true
                )
                Result.success(publishedModel)
            }
        }

        val db = firestoreOrNull
            ?: return Result.failure(IllegalStateException("Cloud Firestore غير مهيأ"))
        val seriesDocRef = db.collection("series").document(cleanSeriesId)
        val rightsDocRef = db.collection("series_rights").document(cleanSeriesId)
        val failAfterStep = simulatedPublishFailAfterEpisodeStepsForTest
        var executedStepsInThisCall = 0

        return try {
            val rightsSnap = rightsDocRef.get().await()
            if (!rightsSnap.exists()) {
                return Result.failure(
                    IllegalStateException("رفض النشر: وثيقة حقوق الملكية (/series_rights/$cleanSeriesId) غير موجودة")
                )
            }
            val rightsDoc = rightsSnap.data.orEmpty()
            validateSeriesRightsDocAgainstRules(
                seriesId = cleanSeriesId,
                expectedVerifiedByUid = null,
                data = rightsDoc
            ).getOrElse { return Result.failure(it) }

            val initialSeriesSnap = seriesDocRef.get().await()
            if (!initialSeriesSnap.exists()) {
                return Result.failure(IllegalStateException("المسلسل ($cleanSeriesId) غير موجود في Firestore"))
            }
            var currentSeriesData = LinkedHashMap<String, Any?>(initialSeriesSnap.data.orEmpty())
            val initialStatus = (currentSeriesData["publicationStatus"] as? String)?.trim()

            val epSnaps = seriesDocRef.collection("episodes").get().await().documents
            if (epSnaps.isEmpty()) {
                return Result.failure(IllegalStateException("رفض النشر: لا توجد حلقات مسجلة تحت المسلسل ($cleanSeriesId)"))
            }

            if (initialStatus == "published" &&
                currentSeriesData["isPublished"] == true &&
                currentSeriesData["publicCatalogEligible"] == true
            ) {
                val epRecords = epSnaps.map { doc ->
                    RawFirestoreEpisodeRecord(
                        id = doc.id.trim(),
                        seriesId = cleanSeriesId,
                        fields = doc.data.orEmpty()
                    )
                }
                return Result.success(
                    buildShortSeriesFromRawRecord(
                        seriesId = cleanSeriesId,
                        seriesFields = currentSeriesData,
                        allRemoteEpRecords = epRecords,
                        baseSeries = null,
                        requirePublishedEpisodesOnly = true
                    )
                )
            }

            if (initialStatus !in setOf("draft", "publishing")) {
                return Result.failure(
                    IllegalStateException("لا يمكن بدء النشر من الحالة الحالية: $initialStatus")
                )
            }

            val rightsHolder = (rightsDoc["rightsHolder"] as? String)?.trim().orEmpty()
            val licenseType = (rightsDoc["licenseType"] as? String)?.trim().orEmpty()
            val effectiveRightsExpireAtMs = if ("licenseExpiresAtEpochMs" in rightsDoc && rightsDoc["licenseExpiresAtEpochMs"] != null) {
                readIntegralLongExact(rightsDoc["licenseExpiresAtEpochMs"])
                    ?: return Result.failure(IllegalArgumentException("حقل licenseExpiresAtEpochMs في وثيقة الحقوق غير صالح"))
            } else {
                PERPETUAL_RIGHTS_EXPIRY_EPOCH_MS
            }
            if (effectiveRightsExpireAtMs <= estimatedServerNowMs) {
                return Result.failure(
                    IllegalStateException("رفض النشر: ترخيص حقوق الملكية منتهي الصلاحية ($effectiveRightsExpireAtMs <= $estimatedServerNowMs)")
                )
            }

            val allEpisodesData = epSnaps.map { doc ->
                val map = LinkedHashMap<String, Any?>(doc.data.orEmpty())
                if (map["episodeId"] == null) map["episodeId"] = doc.id.trim()
                map
            }
            val publishedEpDocs = allEpisodesData
                .filter { it["isPublished"] == true }
                .sortedBy { readIntegralLongExact(it["episodeNumber"]) ?: Long.MAX_VALUE }

            if (publishedEpDocs.isEmpty()) {
                return Result.failure(IllegalStateException("رفض النشر: لا توجد أي حلقة قابلة للنشر (isPublished=true)"))
            }

            for (epData in publishedEpDocs) {
                val epId = (epData["episodeId"] as? String)?.trim().orEmpty()
                validateEpisodeDocAgainstRules(cleanSeriesId, epId, epData).getOrElse {
                    return Result.failure(it)
                }
                val vUrl = (epData["videoUrl"] as? String)?.trim().orEmpty()
                if (!isValidTrustedVideoUrl(vUrl)) {
                    return Result.failure(
                        IllegalArgumentException("رفض النشر: الحلقة ($epId) لا تملك رابط فيديو مباشر موثوق")
                    )
                }
            }

            val pubEpsCount = readIntegralLongExact(currentSeriesData["publishedEpisodesCount"]) ?: -1L
            val totalEpsCount = readIntegralLongExact(currentSeriesData["totalEpisodesCount"]) ?: -1L
            if (pubEpsCount < 1L || pubEpsCount != publishedEpDocs.size.toLong() || totalEpsCount != allEpisodesData.size.toLong()) {
                return Result.failure(
                    IllegalStateException(
                        "رفض النشر: عدم تطابق عدادات المسلسل الأب (total=$totalEpsCount/${allEpisodesData.size}, published=$pubEpsCount/${publishedEpDocs.size})"
                    )
                )
            }

            // Step A: While in 'draft', synchronize rightsHolder and licenseType on /series/{seriesId} if needed.
            // Remember: firestore.rules Branch 2 (status transition) strictly prohibits modifying rightsHolder or licenseType!
            val currentHolder = (currentSeriesData["rightsHolder"] as? String)?.trim().orEmpty()
            val currentLicense = (currentSeriesData["licenseType"] as? String)?.trim().orEmpty()
            if (currentHolder != rightsHolder || currentLicense != licenseType) {
                val currentStatus = (currentSeriesData["publicationStatus"] as? String)?.trim()
                if (currentStatus != "draft") {
                    return Result.failure(
                        IllegalStateException("رفض النشر: عدم تطابق rightsHolder أو licenseType أثناء حالة ($currentStatus) يمنع إكمال النشر")
                    )
                }
                val metaNowMs = simulatedServerNowEpochMsOverride
                    ?: System.currentTimeMillis().coerceAtLeast(1L)
                val descriptiveRightsSync = mapOf<String, Any>(
                    "rightsHolder" to rightsHolder,
                    "licenseType" to licenseType,
                    "updatedAtEpochMs" to metaNowMs,
                    "updatedByUid" to primaryOwnerUid
                )
                val previewDraftSync = LinkedHashMap<String, Any?>(currentSeriesData).apply {
                    putAll(descriptiveRightsSync)
                }
                validateSeriesDocAgainstRules(
                    seriesId = cleanSeriesId,
                    data = previewDraftSync,
                    rightsDocDataOverride = rightsDoc,
                    evaluationTimeEpochMsOverride = estimatedServerNowMs
                ).getOrElse { return Result.failure(it) }

                seriesDocRef.update(descriptiveRightsSync).await()
                currentSeriesData = previewDraftSync
            }

            val alreadyActiveEps = publishedEpDocs.filter { it["seriesIsPublished"] == true }
            val pendingEps = publishedEpDocs.filter { it["seriesIsPublished"] != true }
            var currentAudCount = readIntegralLongExact(currentSeriesData["publishedToAudienceEpisodesCount"]) ?: 0L
            if (currentAudCount != alreadyActiveEps.size.toLong()) {
                return Result.failure(
                    IllegalStateException(
                        "عدم اتساق عداد الجمهور (publishedToAudienceEpisodesCount=$currentAudCount) مع عدد الحلقات المفعلة (${alreadyActiveEps.size})"
                    )
                )
            }

            // Step B: Activate pending episodes one by one in an atomic WriteBatch with parent series counter/status
            for (epData in pendingEps) {
                if (failAfterStep != null && executedStepsInThisCall >= failAfterStep) {
                    return Result.failure(
                        IllegalStateException("SIMULATED_MID_PUBLISH_FAILURE_AFTER_${executedStepsInThisCall}_STEPS")
                    )
                }
                val epId = (epData["episodeId"] as? String)?.trim().orEmpty()
                val epRef = seriesDocRef.collection("episodes").document(epId)
                val stepNowMs = simulatedServerNowEpochMsOverride
                    ?: System.currentTimeMillis().coerceAtLeast(1L)
                val newAudCount = currentAudCount + 1L
                val isFinalStep = (newAudCount == pubEpsCount)

                val epUpdates = mapOf<String, Any>(
                    "seriesIsPublished" to true,
                    "updatedAtEpochMs" to stepNowMs,
                    "updatedByUid" to primaryOwnerUid
                )
                val seriesStepUpdates = mapOf<String, Any>(
                    "publicationStatus" to if (isFinalStep) "published" else "publishing",
                    "isPublished" to isFinalStep,
                    "publicCatalogEligible" to isFinalStep,
                    "rightsExpireAtEpochMs" to if (isFinalStep) effectiveRightsExpireAtMs else 0L,
                    "publishedToAudienceEpisodesCount" to newAudCount,
                    "lastMutatedEpisodeId" to epId,
                    "lastPublishedBatchIndex" to newAudCount,
                    "totalPublishBatches" to pubEpsCount,
                    "updatedAtEpochMs" to stepNowMs,
                    "updatedByUid" to primaryOwnerUid
                )

                val previewSeries = LinkedHashMap<String, Any?>(currentSeriesData).apply {
                    putAll(seriesStepUpdates)
                }
                validateSeriesDocAgainstRules(
                    seriesId = cleanSeriesId,
                    data = previewSeries,
                    rightsDocDataOverride = rightsDoc,
                    evaluationTimeEpochMsOverride = estimatedServerNowMs
                ).getOrElse { return Result.failure(it) }

                val batch = db.batch()
                batch.update(epRef, epUpdates)
                batch.update(seriesDocRef, seriesStepUpdates)
                batch.commit().await()

                currentSeriesData = previewSeries
                currentAudCount = newAudCount
                executedStepsInThisCall++
            }

            // Step C: Idempotent final seal if all episodes already had seriesIsPublished == true while in 'publishing'
            if ((currentSeriesData["publicationStatus"] as? String)?.trim() == "publishing" &&
                currentAudCount == pubEpsCount
            ) {
                if (failAfterStep != null && executedStepsInThisCall >= failAfterStep) {
                    return Result.failure(
                        IllegalStateException("SIMULATED_MID_PUBLISH_FAILURE_BEFORE_FINAL_SEAL")
                    )
                }
                val stepNowMs = simulatedServerNowEpochMsOverride
                    ?: System.currentTimeMillis().coerceAtLeast(1L)
                val sealUpdates = mapOf<String, Any>(
                    "publicationStatus" to "published",
                    "isPublished" to true,
                    "publicCatalogEligible" to true,
                    "rightsExpireAtEpochMs" to effectiveRightsExpireAtMs,
                    "publishedToAudienceEpisodesCount" to pubEpsCount,
                    "lastPublishedBatchIndex" to pubEpsCount,
                    "totalPublishBatches" to pubEpsCount,
                    "updatedAtEpochMs" to stepNowMs,
                    "updatedByUid" to primaryOwnerUid
                )
                val previewSealed = LinkedHashMap<String, Any?>(currentSeriesData).apply {
                    putAll(sealUpdates)
                }
                validateSeriesDocAgainstRules(
                    seriesId = cleanSeriesId,
                    data = previewSealed,
                    rightsDocDataOverride = rightsDoc,
                    evaluationTimeEpochMsOverride = estimatedServerNowMs
                ).getOrElse { return Result.failure(it) }

                seriesDocRef.update(sealUpdates).await()
                currentSeriesData = previewSealed
            }

            // Post-publish verification read from server/emulator
            val finalSeriesSnap = seriesDocRef.get().await()
            val finalSeriesFields = finalSeriesSnap.data.orEmpty()
            val finalEpDocs = seriesDocRef.collection("episodes").get().await().documents
            val finalEpRecords = finalEpDocs.map { doc ->
                RawFirestoreEpisodeRecord(
                    id = doc.id.trim(),
                    seriesId = cleanSeriesId,
                    fields = doc.data.orEmpty()
                )
            }
            val activeAudienceEps = finalEpRecords.count {
                it.fields["isPublished"] == true && it.fields["seriesIsPublished"] == true
            }
            if ((finalSeriesFields["publicationStatus"] as? String)?.trim() != "published" ||
                finalSeriesFields["isPublished"] != true ||
                finalSeriesFields["publicCatalogEligible"] != true ||
                activeAudienceEps.toLong() != pubEpsCount
            ) {
                return Result.failure(
                    IllegalStateException("فشل التحقق النهائي بعد النشر: الحالة أو عدد الحلقات المفعلة للجمهور غير مكتمل")
                )
            }

            val publishedSeriesModel = buildShortSeriesFromRawRecord(
                seriesId = cleanSeriesId,
                seriesFields = finalSeriesFields,
                allRemoteEpRecords = finalEpRecords,
                baseSeries = null,
                requirePublishedEpisodesOnly = true
            )
            Result.success(publishedSeriesModel)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, seriesDocRef.path)
            Result.failure(e)
        }
    }

    /**
     * Executes the multi-step Production Unpublication Lifecycle (`Published / Publishing → Unpublishing → Draft`)
     * via the Firebase SDK in strict compliance with `/firestore.rules`:
     * 1. Requires the caller to be a verified Admin or Primary Owner (`isAdmin()`).
     * 2. Immediately removes the public catalog seal (`isPublished = false`, `publicCatalogEligible = false`,
     *    `rightsExpireAtEpochMs = 0L`, `lastPublishedBatchIndex = 0L`, `totalPublishBatches = 0L`) on the very
     *    first unpublish step so the series vanishes from public `Q1` immediately.
     * 3. Iterates through all episodes currently having `seriesIsPublished == true` (ordered by `episodeNumber` descending)
     *    and commits an atomic `WriteBatch` per episode:
     *    - Episode update: `seriesIsPublished = false`, `updatedAtEpochMs`, `updatedByUid` (ONLY those 3 keys).
     *    - Parent series update: decrements `publishedToAudienceEpisodesCount` by `-1`, sets `lastMutatedEpisodeId = epId`:
     *      - When `currentStatus == "unpublishing" && newAudCount == 0L`, transitions directly to `publicationStatus = "draft"`.
     *      - Otherwise (including when `currentStatus in ["published", "publishing"]` and `newAudCount == 0L`, e.g. a 1-episode series),
     *        transitions to `publicationStatus = "unpublishing"`.
     * 4. If after deactivating all episodes the series is in `publicationStatus == "unpublishing"` with
     *    `publishedToAudienceEpisodesCount == 0L` (which occurs for a 1-episode series or when resuming after the last
     *    episode step), executes the `audDelta == 0` finalization update (`unpublishing -> draft`, `firestore.rules:378-380`).
     * 5. Supports idempotent retry/resume from `unpublishing` without double-decrementing already deactivated episodes.
     */
    suspend fun adminUnpublishSeriesInFirestore(seriesId: String): Result<ShortSeries> {
        val adminUid = requireVerifiedAdminUid().getOrElse { return Result.failure(it) }
        val cleanSeriesId = seriesId.trim()
        if (cleanSeriesId.isEmpty() || cleanSeriesId.length > 128) {
            return Result.failure(IllegalArgumentException("معرف المسلسل غير صالح لسحب النشر"))
        }

        if (isRobolectricWithoutEmulatorEnv) {
            val failAfterStep = simulatedUnpublishFailAfterEpisodeStepsForTest
            var executedStepsInThisCall = 0
            return synchronized(inMemoryFirestoreLock) {
                val currentSeriesOrig = inMemorySeriesDocs[cleanSeriesId]
                    ?: return@synchronized Result.failure(
                        IllegalStateException("المسلسل ($cleanSeriesId) غير موجود في Firestore")
                    )
                var currentSeries = LinkedHashMap<String, Any>(currentSeriesOrig)
                val initialStatus = (currentSeries["publicationStatus"] as? String)?.trim()
                val epMap = inMemoryEpisodeDocs[cleanSeriesId]
                val allEpDocs = epMap?.values?.toList().orEmpty()

                if (initialStatus == "draft" &&
                    currentSeries["isPublished"] == false &&
                    (readIntegralLongExact(currentSeries["publishedToAudienceEpisodesCount"]) ?: 0L) == 0L &&
                    allEpDocs.none { it["seriesIsPublished"] == true }
                ) {
                    val epRecords = allEpDocs.map {
                        RawFirestoreEpisodeRecord(
                            id = (it["episodeId"] as? String).orEmpty(),
                            seriesId = cleanSeriesId,
                            fields = it
                        )
                    }
                    return@synchronized Result.success(
                        buildShortSeriesFromRawRecord(
                            seriesId = cleanSeriesId,
                            seriesFields = currentSeries,
                            allRemoteEpRecords = epRecords,
                            baseSeries = null,
                            requirePublishedEpisodesOnly = false
                        )
                    )
                }

                if (initialStatus !in setOf("published", "publishing", "unpublishing")) {
                    return@synchronized Result.failure(
                        IllegalStateException("لا يمكن سحب النشر من الحالة الحالية: $initialStatus")
                    )
                }

                val activeAudienceEps = allEpDocs
                    .filter { it["seriesIsPublished"] == true }
                    .sortedByDescending { readIntegralLongExact(it["episodeNumber"]) ?: 0L }

                var currentAudCount = readIntegralLongExact(currentSeries["publishedToAudienceEpisodesCount"]) ?: 0L
                if (currentAudCount != activeAudienceEps.size.toLong()) {
                    return@synchronized Result.failure(
                        IllegalStateException(
                            "عدم اتساق عداد الجمهور (publishedToAudienceEpisodesCount=$currentAudCount) مع الحلقات المفعلة (${activeAudienceEps.size})"
                        )
                    )
                }

                for (epDoc in activeAudienceEps) {
                    if (failAfterStep != null && executedStepsInThisCall >= failAfterStep) {
                        return@synchronized Result.failure(
                            IllegalStateException("SIMULATED_MID_UNPUBLISH_FAILURE_AFTER_${executedStepsInThisCall}_STEPS")
                        )
                    }
                    val epId = (epDoc["episodeId"] as? String)?.trim().orEmpty()
                    val stepNow = simulatedServerNowEpochMsOverride ?: System.currentTimeMillis().coerceAtLeast(1L)
                    val newAudCount = currentAudCount - 1L
                    val currentStatus = (currentSeries["publicationStatus"] as? String)?.trim()
                    val targetStatus = if (currentStatus == "unpublishing" && newAudCount == 0L) {
                        "draft"
                    } else {
                        "unpublishing"
                    }

                    val updatedEp = LinkedHashMap<String, Any>(epDoc).apply {
                        put("seriesIsPublished", false)
                        put("updatedAtEpochMs", stepNow)
                        put("updatedByUid", adminUid)
                    }
                    validateEpisodeDocAgainstRules(cleanSeriesId, epId, updatedEp).getOrElse {
                        return@synchronized Result.failure(it)
                    }

                    val updatedSeries = LinkedHashMap<String, Any>(currentSeries).apply {
                        put("publicationStatus", targetStatus)
                        put("isPublished", false)
                        put("publicCatalogEligible", false)
                        put("rightsExpireAtEpochMs", 0L)
                        put("publishedToAudienceEpisodesCount", newAudCount)
                        put("lastMutatedEpisodeId", epId)
                        put("lastPublishedBatchIndex", 0L)
                        put("totalPublishBatches", 0L)
                        put("updatedAtEpochMs", stepNow)
                        put("updatedByUid", adminUid)
                    }
                    if (targetStatus == "draft") {
                        validateSeriesDocAgainstRules(cleanSeriesId, updatedSeries).getOrElse {
                            return@synchronized Result.failure(it)
                        }
                    }

                    epMap!![epId] = updatedEp
                    inMemorySeriesDocs[cleanSeriesId] = updatedSeries
                    currentSeries = updatedSeries
                    currentAudCount = newAudCount
                    executedStepsInThisCall++
                }

                if ((currentSeries["publicationStatus"] as? String)?.trim() == "unpublishing" &&
                    currentAudCount == 0L
                ) {
                    if (failAfterStep != null && executedStepsInThisCall >= failAfterStep) {
                        return@synchronized Result.failure(
                            IllegalStateException("SIMULATED_MID_UNPUBLISH_FAILURE_BEFORE_FINAL_DRAFT")
                        )
                    }
                    val stepNow = simulatedServerNowEpochMsOverride ?: System.currentTimeMillis().coerceAtLeast(1L)
                    val draftSeries = LinkedHashMap<String, Any>(currentSeries).apply {
                        put("publicationStatus", "draft")
                        put("isPublished", false)
                        put("publicCatalogEligible", false)
                        put("rightsExpireAtEpochMs", 0L)
                        put("publishedToAudienceEpisodesCount", 0L)
                        put("lastPublishedBatchIndex", 0L)
                        put("totalPublishBatches", 0L)
                        put("updatedAtEpochMs", stepNow)
                        put("updatedByUid", adminUid)
                    }
                    validateSeriesDocAgainstRules(cleanSeriesId, draftSeries).getOrElse {
                        return@synchronized Result.failure(it)
                    }
                    inMemorySeriesDocs[cleanSeriesId] = draftSeries
                    currentSeries = draftSeries
                }

                val finalEpRecords = inMemoryEpisodeDocs[cleanSeriesId]?.values?.map {
                    RawFirestoreEpisodeRecord(
                        id = (it["episodeId"] as? String).orEmpty(),
                        seriesId = cleanSeriesId,
                        fields = it
                    )
                }.orEmpty()
                val draftModel = buildShortSeriesFromRawRecord(
                    seriesId = cleanSeriesId,
                    seriesFields = currentSeries,
                    allRemoteEpRecords = finalEpRecords,
                    baseSeries = null,
                    requirePublishedEpisodesOnly = false
                )
                Result.success(draftModel)
            }
        }

        val db = firestoreOrNull
            ?: return Result.failure(IllegalStateException("Cloud Firestore غير مهيأ"))
        val seriesDocRef = db.collection("series").document(cleanSeriesId)
        val failAfterStep = simulatedUnpublishFailAfterEpisodeStepsForTest
        var executedStepsInThisCall = 0

        return try {
            val initialSeriesSnap = seriesDocRef.get().await()
            if (!initialSeriesSnap.exists()) {
                return Result.failure(IllegalStateException("المسلسل ($cleanSeriesId) غير موجود في Firestore"))
            }
            var currentSeriesData = LinkedHashMap<String, Any?>(initialSeriesSnap.data.orEmpty())
            val initialStatus = (currentSeriesData["publicationStatus"] as? String)?.trim()

            val epSnaps = seriesDocRef.collection("episodes").get().await().documents
            val allEpisodesData = epSnaps.map { doc ->
                val map = LinkedHashMap<String, Any?>(doc.data.orEmpty())
                if (map["episodeId"] == null) map["episodeId"] = doc.id.trim()
                map
            }

            if (initialStatus == "draft" &&
                currentSeriesData["isPublished"] == false &&
                (readIntegralLongExact(currentSeriesData["publishedToAudienceEpisodesCount"]) ?: 0L) == 0L &&
                allEpisodesData.none { it["seriesIsPublished"] == true }
            ) {
                val epRecords = allEpisodesData.map { epMap ->
                    RawFirestoreEpisodeRecord(
                        id = (epMap["episodeId"] as? String).orEmpty(),
                        seriesId = cleanSeriesId,
                        fields = epMap
                    )
                }
                return Result.success(
                    buildShortSeriesFromRawRecord(
                        seriesId = cleanSeriesId,
                        seriesFields = currentSeriesData,
                        allRemoteEpRecords = epRecords,
                        baseSeries = null,
                        requirePublishedEpisodesOnly = false
                    )
                )
            }

            if (initialStatus !in setOf("published", "publishing", "unpublishing")) {
                return Result.failure(
                    IllegalStateException("لا يمكن سحب النشر من الحالة الحالية: $initialStatus")
                )
            }

            val activeAudienceEps = allEpisodesData
                .filter { it["seriesIsPublished"] == true }
                .sortedByDescending { readIntegralLongExact(it["episodeNumber"]) ?: 0L }

            var currentAudCount = readIntegralLongExact(currentSeriesData["publishedToAudienceEpisodesCount"]) ?: 0L
            if (currentAudCount != activeAudienceEps.size.toLong()) {
                return Result.failure(
                    IllegalStateException(
                        "عدم اتساق عداد الجمهور (publishedToAudienceEpisodesCount=$currentAudCount) مع عدد الحلقات المفعلة (${activeAudienceEps.size})"
                    )
                )
            }

            for (epData in activeAudienceEps) {
                if (failAfterStep != null && executedStepsInThisCall >= failAfterStep) {
                    return Result.failure(
                        IllegalStateException("SIMULATED_MID_UNPUBLISH_FAILURE_AFTER_${executedStepsInThisCall}_STEPS")
                    )
                }
                val epId = (epData["episodeId"] as? String)?.trim().orEmpty()
                val epRef = seriesDocRef.collection("episodes").document(epId)
                val stepNowMs = simulatedServerNowEpochMsOverride
                    ?: System.currentTimeMillis().coerceAtLeast(1L)
                val newAudCount = currentAudCount - 1L
                val currentStatus = (currentSeriesData["publicationStatus"] as? String)?.trim()

                // Per firestore.rules lines 365-371:
                // When oldStatus in ['publishing', 'published'], audDelta == -1 MUST transition to newStatus == 'unpublishing'.
                // When oldStatus == 'unpublishing' and newAudCount == 0, audDelta == -1 can transition directly to 'draft'.
                val targetStatus = if (currentStatus == "unpublishing" && newAudCount == 0L) {
                    "draft"
                } else {
                    "unpublishing"
                }

                val epUpdates = mapOf<String, Any>(
                    "seriesIsPublished" to false,
                    "updatedAtEpochMs" to stepNowMs,
                    "updatedByUid" to adminUid
                )
                val seriesStepUpdates = mapOf<String, Any>(
                    "publicationStatus" to targetStatus,
                    "isPublished" to false,
                    "publicCatalogEligible" to false,
                    "rightsExpireAtEpochMs" to 0L,
                    "publishedToAudienceEpisodesCount" to newAudCount,
                    "lastMutatedEpisodeId" to epId,
                    "lastPublishedBatchIndex" to 0L,
                    "totalPublishBatches" to 0L,
                    "updatedAtEpochMs" to stepNowMs,
                    "updatedByUid" to adminUid
                )

                val previewSeries = LinkedHashMap<String, Any?>(currentSeriesData).apply {
                    putAll(seriesStepUpdates)
                }
                if (targetStatus == "draft") {
                    validateSeriesDocAgainstRules(cleanSeriesId, previewSeries).getOrElse {
                        return Result.failure(it)
                    }
                }

                val batch = db.batch()
                batch.update(epRef, epUpdates)
                batch.update(seriesDocRef, seriesStepUpdates)
                batch.commit().await()

                currentSeriesData = previewSeries
                currentAudCount = newAudCount
                executedStepsInThisCall++
            }

            // Finalize 'unpublishing' -> 'draft' when publishedToAudienceEpisodesCount == 0 (e.g. 1-episode series or resumed unpublish)
            if ((currentSeriesData["publicationStatus"] as? String)?.trim() == "unpublishing" &&
                currentAudCount == 0L
            ) {
                if (failAfterStep != null && executedStepsInThisCall >= failAfterStep) {
                    return Result.failure(
                        IllegalStateException("SIMULATED_MID_UNPUBLISH_FAILURE_BEFORE_FINAL_DRAFT")
                    )
                }
                val stepNowMs = simulatedServerNowEpochMsOverride
                    ?: System.currentTimeMillis().coerceAtLeast(1L)
                val finalizeDraftUpdates = mapOf<String, Any>(
                    "publicationStatus" to "draft",
                    "isPublished" to false,
                    "publicCatalogEligible" to false,
                    "rightsExpireAtEpochMs" to 0L,
                    "publishedToAudienceEpisodesCount" to 0L,
                    "lastPublishedBatchIndex" to 0L,
                    "totalPublishBatches" to 0L,
                    "updatedAtEpochMs" to stepNowMs,
                    "updatedByUid" to adminUid
                )
                val previewDraft = LinkedHashMap<String, Any?>(currentSeriesData).apply {
                    putAll(finalizeDraftUpdates)
                }
                validateSeriesDocAgainstRules(cleanSeriesId, previewDraft).getOrElse {
                    return Result.failure(it)
                }
                seriesDocRef.update(finalizeDraftUpdates).await()
                currentSeriesData = previewDraft
            }

            val finalSeriesSnap = seriesDocRef.get().await()
            val finalSeriesFields = finalSeriesSnap.data.orEmpty()
            val finalEpDocs = seriesDocRef.collection("episodes").get().await().documents
            val finalEpRecords = finalEpDocs.map { doc ->
                RawFirestoreEpisodeRecord(
                    id = doc.id.trim(),
                    seriesId = cleanSeriesId,
                    fields = doc.data.orEmpty()
                )
            }
            if ((finalSeriesFields["publicationStatus"] as? String)?.trim() != "draft" ||
                finalSeriesFields["isPublished"] != false ||
                finalSeriesFields["publicCatalogEligible"] != false ||
                (readIntegralLongExact(finalSeriesFields["publishedToAudienceEpisodesCount"]) ?: -1L) != 0L ||
                finalEpRecords.any { it.fields["seriesIsPublished"] == true }
            ) {
                return Result.failure(
                    IllegalStateException("فشل التحقق النهائي بعد سحب النشر: المسلسل لم يعد إلى وضع المسودة الكاملة")
                )
            }

            val draftSeriesModel = buildShortSeriesFromRawRecord(
                seriesId = cleanSeriesId,
                seriesFields = finalSeriesFields,
                allRemoteEpRecords = finalEpRecords,
                baseSeries = null,
                requirePublishedEpisodesOnly = false
            )
            Result.success(draftSeriesModel)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, seriesDocRef.path)
            Result.failure(e)
        }
    }

    /**
     * Deletes a drama series document from `/series/{seriesId}` in strict compliance with `firestore.rules`:
     * - Series must exist and have `publicationStatus == 'draft'` and `isPublished == false`.
     * - All episode counters (`totalEpisodesCount`, `publishedEpisodesCount`, `publishedToAudienceEpisodesCount`)
     *   must be `0` and zero episode documents may exist under `/series/{seriesId}/episodes`.
     * - Because `firestore.rules` enforces coupled existence constraints:
     *   - `/series/{seriesId}` delete requires `!existsAfter(/series_rights/{seriesId})`
     *   - `/series_rights/{seriesId}` delete requires `isCallerPrimaryOwner() && !existsAfter(/series/{seriesId})`
     *   When `/series_rights/{seriesId}` exists:
     *   - If [deleteSeriesRightsIfPresent] is `false` (default), deletion is rejected.
     *   - If [deleteSeriesRightsIfPresent] is `true`, verifies the caller is the Primary Owner (`requireVerifiedPrimaryOwnerUid()`)
     *     and deletes both `/series/{seriesId}` and `/series_rights/{seriesId}` atomically in a single `WriteBatch`.
     */
    suspend fun adminDeleteSeriesInFirestore(
        seriesId: String,
        deleteSeriesRightsIfPresent: Boolean = false
    ): Result<Unit> {
        requireVerifiedAdminUid().getOrElse { return Result.failure(it) }
        val cleanSeriesId = seriesId.trim()
        if (cleanSeriesId.isEmpty() || cleanSeriesId.length > 128) {
            return Result.failure(IllegalArgumentException("معرف المسلسل غير صالح"))
        }

        if (isRobolectricWithoutEmulatorEnv) {
            if (deleteSeriesRightsIfPresent) {
                val hasRights = synchronized(inMemoryFirestoreLock) {
                    inMemorySeriesRightsDocs.containsKey(cleanSeriesId)
                }
                if (hasRights) {
                    requireVerifiedPrimaryOwnerUid().getOrElse { return Result.failure(it) }
                }
            }
            return synchronized(inMemoryFirestoreLock) {
                val seriesData = inMemorySeriesDocs[cleanSeriesId]
                    ?: return@synchronized Result.failure(
                        IllegalStateException("المسلسل ($cleanSeriesId) غير موجود في Firestore")
                    )
                val pubStatus = (seriesData["publicationStatus"] as? String)?.trim()
                val isPub = seriesData["isPublished"] as? Boolean
                if (pubStatus != "draft" || isPub != false) {
                    return@synchronized Result.failure(
                        IllegalStateException("رفض حذف المسلسل: لا يُسمح بحذف مسلسل غير مسودة (publicationStatus=$pubStatus, isPublished=$isPub)")
                    )
                }
                val totalEps = readIntegralLongExact(seriesData["totalEpisodesCount"]) ?: -1L
                val pubEps = readIntegralLongExact(seriesData["publishedEpisodesCount"]) ?: -1L
                val audEps = readIntegralLongExact(seriesData["publishedToAudienceEpisodesCount"]) ?: -1L
                val remainingEpisodesCount = inMemoryEpisodeDocs[cleanSeriesId]?.size ?: 0
                if (totalEps != 0L || pubEps != 0L || audEps != 0L || remainingEpisodesCount > 0) {
                    return@synchronized Result.failure(
                        IllegalStateException(
                            "رفض حذف المسلسل: يجب أن تكون جميع عدادات الحلقات صفرية ولا توجد حلقات مرتبطة (total=$totalEps, published=$pubEps, audience=$audEps, episodes=$remainingEpisodesCount)"
                        )
                    )
                }
                val hasRights = inMemorySeriesRightsDocs.containsKey(cleanSeriesId)
                if (hasRights && !deleteSeriesRightsIfPresent) {
                    return@synchronized Result.failure(
                        IllegalStateException("رفض حذف المسلسل: توجد وثيقة حقوق ملكية مرتبطة (/series_rights/$cleanSeriesId) تمنع الحذف الفردي")
                    )
                }
                if (hasRights) {
                    inMemorySeriesRightsDocs.remove(cleanSeriesId)
                }
                inMemorySeriesDocs.remove(cleanSeriesId)
                inMemoryEpisodeDocs.remove(cleanSeriesId)
                Result.success(Unit)
            }
        }

        val db = firestoreOrNull
            ?: return Result.failure(IllegalStateException("Cloud Firestore غير مهيأ"))
        val docRef = db.collection("series").document(cleanSeriesId)
        val rightsRef = db.collection("series_rights").document(cleanSeriesId)

        return try {
            val seriesSnap = docRef.get().await()
            if (!seriesSnap.exists()) {
                return Result.failure(IllegalStateException("المسلسل ($cleanSeriesId) غير موجود في Firestore"))
            }
            val seriesData = seriesSnap.data.orEmpty()
            val pubStatus = (seriesData["publicationStatus"] as? String)?.trim()
            val isPub = seriesData["isPublished"] as? Boolean
            if (pubStatus != "draft" || isPub != false) {
                return Result.failure(
                    IllegalStateException("رفض حذف المسلسل: لا يُسمح بحذف مسلسل غير مسودة (publicationStatus=$pubStatus, isPublished=$isPub)")
                )
            }
            val totalEps = readIntegralLongExact(seriesData["totalEpisodesCount"]) ?: -1L
            val pubEps = readIntegralLongExact(seriesData["publishedEpisodesCount"]) ?: -1L
            val audEps = readIntegralLongExact(seriesData["publishedToAudienceEpisodesCount"]) ?: -1L
            val epSnap = docRef.collection("episodes").limit(1).get().await()
            if (totalEps != 0L || pubEps != 0L || audEps != 0L || !epSnap.isEmpty) {
                return Result.failure(
                    IllegalStateException(
                        "رفض حذف المسلسل: يجب حذف جميع الحلقات وتصفير العدادات قبل حذف المسلسل (total=$totalEps, published=$pubEps, audience=$audEps)"
                    )
                )
            }
            val primaryOwnerCheck = requireVerifiedPrimaryOwnerUid()
            val isCallerPrimaryOwner = primaryOwnerCheck.isSuccess
            if (isCallerPrimaryOwner) {
                val rightsSnap = rightsRef.get().await()
                val rightsExists = rightsSnap.exists()
                if (rightsExists && !deleteSeriesRightsIfPresent) {
                    return Result.failure(
                        IllegalStateException("رفض حذف المسلسل: توجد وثيقة حقوق ملكية مرتبطة (/series_rights/$cleanSeriesId) تمنع الحذف الفردي")
                    )
                }
                if (deleteSeriesRightsIfPresent && rightsExists) {
                    val batch = db.batch()
                    batch.delete(docRef)
                    batch.delete(rightsRef)
                    batch.commit().await()
                } else {
                    docRef.delete().await()
                }
            } else {
                // Non-Primary-Owner Admin: never assume /series_rights does not exist and never attempt to read or delete /series_rights.
                // Attempt standalone /series delete (which succeeds if no /series_rights document exists);
                // if rejected with PERMISSION_DENIED because /series_rights exists, return an explicit Primary Owner requirement error.
                try {
                    docRef.delete().await()
                } catch (e: com.google.firebase.firestore.FirebaseFirestoreException) {
                    if (e.code == com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                        val reasonMsg = if (deleteSeriesRightsIfPresent) {
                            "رفض حذف المسلسل ($cleanSeriesId): المسلسل مرتبط بوثيقة حقوق ملكية (/series_rights/$cleanSeriesId) والحذف المقترن لوثيقة الحقوق يتطلب صلاحية المالك الرئيسي (Primary Owner) حصراً"
                        } else {
                            "رفض حذف المسلسل ($cleanSeriesId): توجد وثيقة حقوق ملكية مرتبطة (/series_rights/$cleanSeriesId) تمنع الحذف الفردي، وحذفها يتطلب صلاحية المالك الرئيسي (Primary Owner)"
                        }
                        handleFirestoreError(e, OperationType.DELETE, docRef.path)
                        return Result.failure(SecurityException(reasonMsg, e))
                    }
                    throw e
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docRef.path)
            Result.failure(e)
        }
    }

    /**
     * Creates or updates an episode document under `/series/{seriesId}/episodes/{episodeId}`
     * and atomically synchronizes the parent series counters in `/series/{seriesId}` in a single `WriteBatch`,
     * strictly matching `isValidEpisodeSchema`, `isParentSeriesSyncedWithEpisodeCreate`, and
     * `isParentSeriesSyncedWithEpisodeUpdate` in `firestore.rules`.
     *
     * Invariants enforced:
     * - Never writes a partial parent `/series/{seriesId}` document. Requires the parent series to exist
     *   in Firestore and be in `publicationStatus == 'draft'` and `isPublished == false`.
     * - Writes all 14 valid fields of `isValidEpisodeSchema` with `seriesIsPublished = false` in draft mode.
     * - Enforces `((isPublished == false && videoUrl == '') || isValidTrustedVideoUrl(videoUrl))`.
     * - Increments `totalEpisodesCount` by `+1` ONLY when creating a new episode document; keeps
     *   `totalEpisodesCount` unchanged when updating an existing episode document.
     * - Adjusts `publishedEpisodesCount` by `+1` / `-1` / `0` according to `isPublished` delta,
     *   keeps `publishedToAudienceEpisodesCount == 0`, and sets `lastMutatedEpisodeId = episode.id`.
     */
    suspend fun adminUpsertEpisodeInFirestore(
        seriesId: String,
        episode: Episode,
        parentSeries: ShortSeries? = null,
        isPublished: Boolean? = null,
        isLockedByDefault: Boolean? = null,
        unlockCostCoins: Int? = null
    ): Result<Unit> {
        val adminUid = requireVerifiedAdminUid().getOrElse { return Result.failure(it) }
        val cleanSeriesId = seriesId.trim()
        val cleanEpisodeId = episode.id.trim()
        if (cleanSeriesId.isEmpty() || cleanSeriesId.length > 128) {
            return Result.failure(IllegalArgumentException("معرف المسلسل غير صالح"))
        }
        if (cleanEpisodeId.isEmpty() || cleanEpisodeId.length > 128) {
            return Result.failure(IllegalArgumentException("معرف الحلقة غير صالح"))
        }
        if (episode.seriesId.trim().isNotEmpty() && episode.seriesId.trim() != cleanSeriesId) {
            return Result.failure(IllegalArgumentException("معرف المسلسل داخل الحلقة لا يطابق المسلسل الأب"))
        }
        val cleanVideoUrl = (episode.effectiveVideoUrl ?: "").trim()
        if (cleanVideoUrl.isNotEmpty() && !isValidTrustedVideoUrl(cleanVideoUrl)) {
            return Result.failure(
                IllegalArgumentException("رابط الفيديو غير موثوق أو لا يطابق صيغة Cloudinary/Firebase Storage المعتمدة في قواعد الأمان")
            )
        }
        if (isPublished == true && cleanVideoUrl.isEmpty()) {
            return Result.failure(
                IllegalArgumentException("لا يمكن نشر حلقة (isPublished=true) بدون رابط فيديو مباشر موثوق")
            )
        }
        val resolvedIsPublished = isPublished ?: cleanVideoUrl.isNotEmpty()
        val resolvedIsLockedByDefault = isLockedByDefault
            ?: if (episode.hasValidLockMetadata) episode.isLockedByDefault else false
        val resolvedUnlockCostCoins = (unlockCostCoins
            ?: if (episode.hasValidLockMetadata) episode.unlockCostCoins else 0).toLong()
        val nowMs = System.currentTimeMillis().coerceAtLeast(1L)

        val episodePayload = LinkedHashMap<String, Any>().apply {
            put("episodeId", cleanEpisodeId)
            put("seriesId", cleanSeriesId)
            put("episodeNumber", episode.episodeNumber.toLong())
            put("title", episode.title.trim())
            put("synopsis", episode.synopsis.trim())
            put("durationLabel", episode.durationLabel.trim())
            put("durationSeconds", episode.durationSeconds.toLong())
            put("videoUrl", cleanVideoUrl)
            put("isPublished", resolvedIsPublished)
            put("seriesIsPublished", false)
            put("isLockedByDefault", resolvedIsLockedByDefault)
            put("unlockCostCoins", resolvedUnlockCostCoins)
            put("updatedAtEpochMs", nowMs)
            put("updatedByUid", adminUid)
        }
        validateEpisodeDocAgainstRules(cleanSeriesId, cleanEpisodeId, episodePayload).getOrElse {
            return Result.failure(it)
        }

        if (isRobolectricWithoutEmulatorEnv) {
            return synchronized(inMemoryFirestoreLock) {
                val beforeSeries = inMemorySeriesDocs[cleanSeriesId]
                    ?: return@synchronized Result.failure(
                        IllegalStateException("المسلسل الأب ($cleanSeriesId) غير موجود في Firestore؛ يجب إنشاء المسلسل أولاً قبل حفظ الحلقات")
                    )
                val parentStatus = (beforeSeries["publicationStatus"] as? String)?.trim()
                val parentIsPub = beforeSeries["isPublished"] as? Boolean
                val parentEligible = beforeSeries["publicCatalogEligible"] as? Boolean
                if (parentStatus != "draft" || parentIsPub != false || parentEligible != false) {
                    return@synchronized Result.failure(
                        IllegalStateException("لا تسمح قواعد Firestore بإضافة أو تعديل حلقة إلا عندما يكون المسلسل الأب في حالة مسودة (draft)")
                    )
                }
                val oldTotal = readIntegralLongExact(beforeSeries["totalEpisodesCount"]) ?: -1L
                val oldPublished = readIntegralLongExact(beforeSeries["publishedEpisodesCount"]) ?: -1L
                val oldAudience = readIntegralLongExact(beforeSeries["publishedToAudienceEpisodesCount"]) ?: -1L
                if (oldTotal < 0L || oldPublished < 0L || oldPublished > oldTotal || oldAudience != 0L) {
                    return@synchronized Result.failure(
                        IllegalStateException("عدادات المسلسل الأب غير صالحة قبل حفظ الحلقة")
                    )
                }

                val seriesEpisodes = inMemoryEpisodeDocs.getOrPut(cleanSeriesId) { LinkedHashMap() }
                val existingEpisode = seriesEpisodes[cleanEpisodeId]
                val newCounterVal = if (resolvedIsPublished) 1L else 0L
                val (newTotal, newPublished) = if (existingEpisode == null) {
                    (oldTotal + 1L) to (oldPublished + newCounterVal)
                } else {
                    val oldEpPub = (existingEpisode["isPublished"] as? Boolean) == true
                    val oldCounterVal = if (oldEpPub) 1L else 0L
                    oldTotal to (oldPublished + (newCounterVal - oldCounterVal))
                }
                if (newTotal < 0L || newPublished < 0L || newPublished > newTotal) {
                    return@synchronized Result.failure(
                        IllegalStateException("عدادات المسلسل الأب الناتجة غير متسقة (total=$newTotal, published=$newPublished)")
                    )
                }

                val updatedSeriesDoc = LinkedHashMap<String, Any>(beforeSeries).apply {
                    put("totalEpisodesCount", newTotal)
                    put("publishedEpisodesCount", newPublished)
                    put("publishedToAudienceEpisodesCount", 0L)
                    put("lastMutatedEpisodeId", cleanEpisodeId)
                    put("updatedAtEpochMs", nowMs)
                    put("updatedByUid", adminUid)
                }
                validateSeriesDocAgainstRules(cleanSeriesId, updatedSeriesDoc).getOrElse {
                    return@synchronized Result.failure(it)
                }

                // Atomic commit of both episode and parent series counters
                seriesEpisodes[cleanEpisodeId] = episodePayload
                inMemorySeriesDocs[cleanSeriesId] = updatedSeriesDoc
                Result.success(Unit)
            }
        }

        val db = firestoreOrNull
            ?: return Result.failure(IllegalStateException("Cloud Firestore غير مهيأ"))
        val seriesDocRef = db.collection("series").document(cleanSeriesId)
        val epDocRef = seriesDocRef.collection("episodes").document(cleanEpisodeId)

        return try {
            val parentSnap = seriesDocRef.get().await()
            if (!parentSnap.exists()) {
                return Result.failure(
                    IllegalStateException("المسلسل الأب ($cleanSeriesId) غير موجود في Firestore؛ يجب إنشاء المسلسل أولاً قبل حفظ الحلقات")
                )
            }
            val beforeSeries = parentSnap.data.orEmpty()
            val parentStatus = (beforeSeries["publicationStatus"] as? String)?.trim()
            val parentIsPub = beforeSeries["isPublished"] as? Boolean
            val parentEligible = beforeSeries["publicCatalogEligible"] as? Boolean
            if (parentStatus != "draft" || parentIsPub != false || parentEligible != false) {
                return Result.failure(
                    IllegalStateException("لا تسمح قواعد Firestore بإضافة أو تعديل حلقة إلا عندما يكون المسلسل الأب في حالة مسودة (draft)")
                )
            }
            val oldTotal = readIntegralLongExact(beforeSeries["totalEpisodesCount"]) ?: -1L
            val oldPublished = readIntegralLongExact(beforeSeries["publishedEpisodesCount"]) ?: -1L
            val oldAudience = readIntegralLongExact(beforeSeries["publishedToAudienceEpisodesCount"]) ?: -1L
            if (oldTotal < 0L || oldPublished < 0L || oldPublished > oldTotal || oldAudience != 0L) {
                return Result.failure(
                    IllegalStateException("عدادات المسلسل الأب غير صالحة قبل حفظ الحلقة")
                )
            }

            val existingEpSnap = epDocRef.get().await()
            val newCounterVal = if (resolvedIsPublished) 1L else 0L
            val (newTotal, newPublished) = if (!existingEpSnap.exists()) {
                (oldTotal + 1L) to (oldPublished + newCounterVal)
            } else {
                val oldEpPub = existingEpSnap.getBoolean("isPublished") == true
                val oldCounterVal = if (oldEpPub) 1L else 0L
                oldTotal to (oldPublished + (newCounterVal - oldCounterVal))
            }
            if (newTotal < 0L || newPublished < 0L || newPublished > newTotal) {
                return Result.failure(
                    IllegalStateException("عدادات المسلسل الأب الناتجة غير متسقة (total=$newTotal, published=$newPublished)")
                )
            }

            val seriesCounterUpdates = mapOf<String, Any>(
                "totalEpisodesCount" to newTotal,
                "publishedEpisodesCount" to newPublished,
                "publishedToAudienceEpisodesCount" to 0L,
                "lastMutatedEpisodeId" to cleanEpisodeId,
                "updatedAtEpochMs" to nowMs,
                "updatedByUid" to adminUid
            )
            val mergedSeriesPreview = LinkedHashMap<String, Any?>().apply {
                putAll(beforeSeries)
                putAll(seriesCounterUpdates)
            }
            validateSeriesDocAgainstRules(cleanSeriesId, mergedSeriesPreview).getOrElse {
                return Result.failure(it)
            }

            val batch = db.batch()
            batch.set(epDocRef, episodePayload)
            batch.update(seriesDocRef, seriesCounterUpdates)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, epDocRef.path)
            Result.failure(e)
        }
    }

    /**
     * Atomically deletes `/series/{seriesId}/episodes/{episodeId}`, deletes `/episode_stats/{episodeId}`
     * (if present), and decrements the parent series counters on `/series/{seriesId}` in a single `WriteBatch`,
     * strictly matching `isParentSeriesSyncedWithEpisodeDelete` and `/episode_stats/{episodeId}` delete rules.
     *
     * Dependent Comments Cleanup (Correction 02B-5B):
     * - After verifying all series, episode, stats, and counter preconditions, inspects
     *   `/series/{seriesId}/episodes/{episodeId}/comments` and deletes all child comments in bounded batches
     *   (<= [MAX_COMMENT_DELETE_BATCH_SIZE] = 450 ops per batch) until the subcollection is completely empty.
     * - If any comment batch fails (or is interrupted), the episode document, `/episode_stats/{episodeId}`,
     *   and parent series counters remain completely untouched, and a retry safely resumes deleting remaining comments.
     */
    suspend fun adminDeleteEpisodeInFirestore(seriesId: String, episodeId: String): Result<Unit> {
        val adminUid = requireVerifiedAdminUid().getOrElse { return Result.failure(it) }
        val cleanSeriesId = seriesId.trim()
        val cleanEpisodeId = episodeId.trim()
        if (cleanSeriesId.isEmpty() || cleanSeriesId.length > 128 || cleanEpisodeId.isEmpty() || cleanEpisodeId.length > 128) {
            return Result.failure(IllegalArgumentException("معرف المسلسل أو الحلقة غير صالح"))
        }
        val nowMs = System.currentTimeMillis().coerceAtLeast(1L)

        if (isRobolectricWithoutEmulatorEnv) {
            return synchronized(inMemoryFirestoreLock) {
                val beforeSeries = inMemorySeriesDocs[cleanSeriesId]
                    ?: return@synchronized Result.failure(
                        IllegalStateException("المسلسل الأب ($cleanSeriesId) غير موجود في Firestore")
                    )
                val parentStatus = (beforeSeries["publicationStatus"] as? String)?.trim()
                val parentIsPub = beforeSeries["isPublished"] as? Boolean
                val parentEligible = beforeSeries["publicCatalogEligible"] as? Boolean
                if (parentStatus != "draft" || parentIsPub != false || parentEligible != false) {
                    return@synchronized Result.failure(
                        IllegalStateException("لا تسمح قواعد Firestore بحذف حلقة إلا عندما يكون المسلسل الأب في حالة مسودة (draft)")
                    )
                }
                val seriesEpisodes = inMemoryEpisodeDocs[cleanSeriesId]
                val existingEp = seriesEpisodes?.get(cleanEpisodeId)
                    ?: return@synchronized Result.failure(
                        IllegalStateException("الحلقة ($cleanEpisodeId) غير موجودة تحت المسلسل ($cleanSeriesId)")
                    )

                val existingStats = inMemoryEpisodeStatsDocs[cleanEpisodeId]
                if (existingStats != null) {
                    val statsSeriesId = (existingStats["seriesId"] as? String)?.trim()
                    if (statsSeriesId != cleanSeriesId) {
                        return@synchronized Result.failure(
                            IllegalStateException("تعارض seriesId في وثيقة episode_stats/$cleanEpisodeId يمنع الحذف الذري")
                        )
                    }
                }

                val oldTotal = readIntegralLongExact(beforeSeries["totalEpisodesCount"]) ?: -1L
                val oldPublished = readIntegralLongExact(beforeSeries["publishedEpisodesCount"]) ?: -1L
                val oldAudience = readIntegralLongExact(beforeSeries["publishedToAudienceEpisodesCount"]) ?: -1L
                val wasPublishedVal = if ((existingEp["isPublished"] as? Boolean) == true) 1L else 0L
                val newTotal = oldTotal - 1L
                val newPublished = oldPublished - wasPublishedVal

                if (oldAudience != 0L || newTotal < 0L || newPublished < 0L || newPublished > newTotal) {
                    return@synchronized Result.failure(
                        IllegalStateException(
                            "رفض حذف الحلقة لمنع عدادات سالبة أو غير متسقة (total=$oldTotal->$newTotal, published=$oldPublished->$newPublished)"
                        )
                    )
                }

                val updatedSeriesDoc = LinkedHashMap<String, Any>(beforeSeries).apply {
                    put("totalEpisodesCount", newTotal)
                    put("publishedEpisodesCount", newPublished)
                    put("publishedToAudienceEpisodesCount", 0L)
                    put("lastMutatedEpisodeId", cleanEpisodeId)
                    put("updatedAtEpochMs", nowMs)
                    put("updatedByUid", adminUid)
                }
                validateSeriesDocAgainstRules(cleanSeriesId, updatedSeriesDoc).getOrElse {
                    return@synchronized Result.failure(it)
                }

                val commentsKey = buildEpisodeCommentsStoreKey(cleanSeriesId, cleanEpisodeId)
                val commentsMap = inMemoryEpisodeCommentDocs[commentsKey]
                if (commentsMap != null && commentsMap.isNotEmpty()) {
                    simulatedCommentDeleteFailureForTest?.let { return@synchronized Result.failure(it) }
                    val failAfterBatches = simulatedBulkCommentDeleteFailAfterBatchesForTest
                    var batchesCommitted = 0
                    while (commentsMap.isNotEmpty()) {
                        if (failAfterBatches != null && batchesCommitted >= failAfterBatches) {
                            return@synchronized Result.failure(
                                IllegalStateException("SIMULATED_COMMENT_BATCH_DELETE_FAILURE_AFTER_${batchesCommitted}_BATCHES")
                            )
                        }
                        val batchKeys = commentsMap.keys.take(MAX_COMMENT_DELETE_BATCH_SIZE).toList()
                        batchKeys.forEach { commentsMap.remove(it) }
                        batchesCommitted++
                    }
                }
                inMemoryEpisodeCommentDocs.remove(commentsKey)

                // Atomic commit: delete episode, delete episode_stats, and update parent series counters
                seriesEpisodes.remove(cleanEpisodeId)
                inMemoryEpisodeStatsDocs.remove(cleanEpisodeId)
                inMemorySeriesDocs[cleanSeriesId] = updatedSeriesDoc
                Result.success(Unit)
            }
        }

        val db = firestoreOrNull
            ?: return Result.failure(IllegalStateException("Cloud Firestore غير مهيأ"))
        val seriesDocRef = db.collection("series").document(cleanSeriesId)
        val epDocRef = seriesDocRef.collection("episodes").document(cleanEpisodeId)
        val statsDocRef = db.collection("episode_stats").document(cleanEpisodeId)
        val commentsColRef = epDocRef.collection("comments")

        return try {
            val parentSnap = seriesDocRef.get().await()
            if (!parentSnap.exists()) {
                return Result.failure(IllegalStateException("المسلسل الأب ($cleanSeriesId) غير موجود في Firestore"))
            }
            val beforeSeries = parentSnap.data.orEmpty()
            val parentStatus = (beforeSeries["publicationStatus"] as? String)?.trim()
            val parentIsPub = beforeSeries["isPublished"] as? Boolean
            val parentEligible = beforeSeries["publicCatalogEligible"] as? Boolean
            if (parentStatus != "draft" || parentIsPub != false || parentEligible != false) {
                return Result.failure(
                    IllegalStateException("لا تسمح قواعد Firestore بحذف حلقة إلا عندما يكون المسلسل الأب في حالة مسودة (draft)")
                )
            }

            val epSnap = epDocRef.get().await()
            if (!epSnap.exists()) {
                return Result.failure(
                    IllegalStateException("الحلقة ($cleanEpisodeId) غير موجودة تحت المسلسل ($cleanSeriesId)")
                )
            }

            val statsSnap = statsDocRef.get().await()
            if (statsSnap.exists()) {
                val statsSeriesId = statsSnap.getString("seriesId")?.trim()
                if (statsSeriesId != cleanSeriesId) {
                    return Result.failure(
                        IllegalStateException("تعارض seriesId في وثيقة episode_stats/$cleanEpisodeId يمنع الحذف الذري")
                    )
                }
            }

            val oldTotal = readIntegralLongExact(beforeSeries["totalEpisodesCount"]) ?: -1L
            val oldPublished = readIntegralLongExact(beforeSeries["publishedEpisodesCount"]) ?: -1L
            val oldAudience = readIntegralLongExact(beforeSeries["publishedToAudienceEpisodesCount"]) ?: -1L
            val wasPublishedVal = if (epSnap.getBoolean("isPublished") == true) 1L else 0L
            val newTotal = oldTotal - 1L
            val newPublished = oldPublished - wasPublishedVal

            if (oldAudience != 0L || newTotal < 0L || newPublished < 0L || newPublished > newTotal) {
                return Result.failure(
                    IllegalStateException(
                        "رفض حذف الحلقة لمنع عدادات سالبة أو غير متسقة (total=$oldTotal->$newTotal, published=$oldPublished->$newPublished)"
                    )
                )
            }

            val seriesCounterUpdates = mapOf<String, Any>(
                "totalEpisodesCount" to newTotal,
                "publishedEpisodesCount" to newPublished,
                "publishedToAudienceEpisodesCount" to 0L,
                "lastMutatedEpisodeId" to cleanEpisodeId,
                "updatedAtEpochMs" to nowMs,
                "updatedByUid" to adminUid
            )
            val mergedSeriesPreview = LinkedHashMap<String, Any?>().apply {
                putAll(beforeSeries)
                putAll(seriesCounterUpdates)
            }
            validateSeriesDocAgainstRules(cleanSeriesId, mergedSeriesPreview).getOrElse {
                return Result.failure(it)
            }

            // Step 1: Delete all dependent comments under /series/{seriesId}/episodes/{episodeId}/comments
            // in bounded batches (<= 450 ops per batch) BEFORE deleting the episode or decrementing parent counters.
            val failAfterBatches = simulatedBulkCommentDeleteFailAfterBatchesForTest
            var commentBatchesCommitted = 0
            while (true) {
                val commentPageSnap = commentsColRef
                    .limit(MAX_COMMENT_DELETE_BATCH_SIZE.toLong())
                    .get()
                    .await()
                if (commentPageSnap.isEmpty) {
                    break
                }
                simulatedCommentDeleteFailureForTest?.let { throw it }
                if (failAfterBatches != null && commentBatchesCommitted >= failAfterBatches) {
                    throw IllegalStateException("SIMULATED_COMMENT_BATCH_DELETE_FAILURE_AFTER_${commentBatchesCommitted}_BATCHES")
                }
                val commentBatch = db.batch()
                for (commentDoc in commentPageSnap.documents) {
                    commentBatch.delete(commentDoc.reference)
                }
                commentBatch.commit().await()
                commentBatchesCommitted++
            }

            val remainingCommentsCheck = commentsColRef.limit(1).get().await()
            if (!remainingCommentsCheck.isEmpty) {
                return Result.failure(
                    IllegalStateException("تعذر حذف الحلقة ($cleanEpisodeId): لا تزال هناك تعليقات تابعة لم يكتمل حذفها")
                )
            }

            // Step 2: Atomic deletion of episode + episode_stats and parent series counter update
            val batch = db.batch()
            batch.delete(epDocRef)
            if (statsSnap.exists()) {
                batch.delete(statsDocRef)
            }
            batch.update(seriesDocRef, seriesCounterUpdates)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, epDocRef.path)
            Result.failure(e)
        }
    }

    private val REQUIRED_MANAGED_USER_KEYS = setOf(
        "uid",
        "displayName",
        "email",
        "role",
        "isPremium",
        "isSuspended",
        "lastActiveLabel",
        "updatedAtEpochMs"
    )
    private val ALLOWED_MANAGED_USER_KEYS = REQUIRED_MANAGED_USER_KEYS + setOf("updatedByUid")
    private val VALID_MANAGED_USER_ROLES = setOf("user", "moderator", "admin", "owner")

    /**
     * Validates a `/managed_users/{targetUserId}` document map against `match /managed_users/{targetUserId}`
     * in `firestore.rules` (lines 1276–1320).
     */
    fun validateManagedUserDocAgainstRules(
        targetUserId: String,
        data: Map<String, Any?>
    ): Result<Unit> {
        val cleanTargetUid = targetUserId.trim()
        if (cleanTargetUid.isEmpty() || cleanTargetUid.length > 128) {
            return Result.failure(IllegalArgumentException("معرف المستخدم الهدف غير صالح"))
        }
        if (!data.keys.containsAll(REQUIRED_MANAGED_USER_KEYS)) {
            val missing = REQUIRED_MANAGED_USER_KEYS - data.keys
            return Result.failure(
                IllegalArgumentException("حقول إلزامية مفقودة في /managed_users/$cleanTargetUid: $missing")
            )
        }
        if (!ALLOWED_MANAGED_USER_KEYS.containsAll(data.keys)) {
            val extra = data.keys - ALLOWED_MANAGED_USER_KEYS
            return Result.failure(
                IllegalArgumentException("حقول غير مسموحة في /managed_users/$cleanTargetUid: $extra")
            )
        }
        val uidVal = data["uid"] as? String
        if (uidVal != cleanTargetUid) {
            return Result.failure(IllegalArgumentException("حقل uid داخل الوثيقة يجب أن يطابق معرف المستند ($cleanTargetUid)"))
        }
        val displayName = data["displayName"] as? String
        if (displayName == null || displayName.isEmpty() || displayName.length > 100) {
            return Result.failure(IllegalArgumentException("حقل displayName يجب أن يكون نصاً بطول 1..100 حرف"))
        }
        val email = data["email"] as? String
        if (email == null || email.length < 3 || email.length > 254) {
            return Result.failure(IllegalArgumentException("حقل email يجب أن يكون نصاً بطول 3..254 حرف"))
        }
        val role = data["role"] as? String
        if (role == null || role !in VALID_MANAGED_USER_ROLES) {
            return Result.failure(IllegalArgumentException("حقل role يجب أن يكون ضمن القيم المعتمدة: $VALID_MANAGED_USER_ROLES"))
        }
        if (data["isPremium"] !is Boolean) {
            return Result.failure(IllegalArgumentException("حقل isPremium يجب أن يكون منطقياً (bool)"))
        }
        val isSuspended = data["isSuspended"] as? Boolean
            ?: return Result.failure(IllegalArgumentException("حقل isSuspended يجب أن يكون منطقياً (bool)"))
        if (isSuspended && role != "user") {
            return Result.failure(
                IllegalArgumentException(
                    "قواعد Firestore (isRoleSyncedAfter) تمنع تعليق مستخدم يحمل دوراً إدارياً نشطاً ($role)؛ يجب سحب الدور إلى 'user' عند التعليق"
                )
            )
        }
        val lastActiveLabel = data["lastActiveLabel"] as? String
        if (lastActiveLabel == null || lastActiveLabel.isEmpty() || lastActiveLabel.length > 60) {
            return Result.failure(IllegalArgumentException("حقل lastActiveLabel إلزامي ويجب أن يكون نصاً بطول 1..60 حرف"))
        }
        if (readIntegralLongExact(data["updatedAtEpochMs"]) == null) {
            return Result.failure(IllegalArgumentException("حقل updatedAtEpochMs يجب أن يكون عدداً صحيحاً (int)"))
        }
        if ("updatedByUid" in data) {
            val updatedBy = data["updatedByUid"] as? String
            if (updatedBy == null || updatedBy.isEmpty() || updatedBy.length > 128) {
                return Result.failure(IllegalArgumentException("حقل updatedByUid يجب أن يكون نصاً غير فارغ بطول 1..128 حرف"))
            }
        }
        return Result.success(Unit)
    }

    /**
     * Atomically updates a user record in `/managed_users/{uid}` along with `/admins/{uid}` and
     * `/app_config/owner_guard` (when needed) in a single atomic `WriteBatch`, strictly complying
     * with `firestore.rules` (`match /managed_users/{targetUserId}`, `match /admins/{adminUid}`,
     * `match /app_config/owner_guard`, `isRoleSyncedAfter(targetUserId)`, and `isAuthorizedByPrimaryOwnerAfter(targetUserId)`).
     */
    suspend fun adminUpsertManagedUserInFirestore(
        user: ManagedUser,
        rawPayloadOverrideForTest: Map<String, Any?>? = null
    ): Result<Unit> {
        simulatedManagedUserWriteFailureForTest?.let { return Result.failure(it) }
        val callerVerification = verifyCurrentUserAdminRole()
        val callerUid = callerVerification.uid?.trim()
        val activeUid = resolveActiveAuthUid()
        if (!callerVerification.isVerifiedAdmin || callerUid.isNullOrEmpty() || activeUid == null || callerUid != activeUid) {
            return Result.failure(
                SecurityException("رفض الوصول: العملية محجوبة لغير المالك/المدير الموثق عبر Firebase (${callerVerification.reason})")
            )
        }
        val callerIsOwner = callerVerification.role == AdminRole.OWNER
        val callerIsPrimaryOwner = callerIsOwner && callerVerification.isPrimaryOwner

        val targetUid = user.uid.trim()
        if (targetUid.isEmpty() || targetUid.length > 128) {
            return Result.failure(IllegalArgumentException("معرف المستخدم الهدف غير صالح"))
        }

        val nowMs = System.currentTimeMillis().coerceAtLeast(1L)
        val cleanDisplayName = user.displayName.trim()
        val cleanEmail = user.email.trim()
        val targetRoleStr = user.role.firestoreValue.trim().lowercase()
        val cleanLastActiveLabel = user.lastActiveLabel.trim().take(60)

        val managedPayload: Map<String, Any?> = rawPayloadOverrideForTest ?: LinkedHashMap<String, Any>().apply {
            put("uid", targetUid)
            put("displayName", cleanDisplayName)
            put("email", cleanEmail)
            put("role", targetRoleStr)
            put("isPremium", user.isPremium)
            put("isSuspended", user.isSuspended)
            put("lastActiveLabel", cleanLastActiveLabel)
            put("updatedByUid", callerUid)
            put("updatedAtEpochMs", nowMs)
        }

        validateManagedUserDocAgainstRules(targetUid, managedPayload).getOrElse {
            return Result.failure(it)
        }

        if (isRobolectricWithoutEmulatorEnv) {
            return synchronized(inMemoryFirestoreLock) {
                val existingManaged = inMemoryManagedUsersDocs[targetUid]
                val existingAdmin = inMemoryAdminDocs[targetUid]
                val guardReadFailedInSim = simulatedOwnerGuardReadFailureForTest != null
                val ownerGuard = if (guardReadFailedInSim) null else inMemoryOwnerGuardDoc

                val existingAdminEnabled = (existingAdmin?.get("enabled") as? Boolean) == true
                val existingAdminRole = (existingAdmin?.get("role") as? String)?.trim()?.lowercase()
                val existingManagedRole = (existingManaged?.get("role") as? String)?.trim()?.lowercase()
                val existingAdminIsPrimary = (existingAdmin?.get("isPrimaryOwner") as? Boolean) == true
                val involvesOwnerAccount = existingAdminIsPrimary ||
                    (existingAdminEnabled && existingAdminRole == "owner") ||
                    existingManagedRole == "owner" ||
                    targetRoleStr == "owner"

                if (callerIsOwner && involvesOwnerAccount) {
                    if (guardReadFailedInSim || ownerGuard == null) {
                        return@synchronized Result.failure(
                            IllegalStateException(
                                "رفض العملية (Fail-Closed): تعذر قراءة وثيقة /app_config/owner_guard للتحقق من هوية المالك الأساسي — تم إيقاف الكتابة لمنع خفض أو مسح علامة المالك الأساسي"
                            )
                        )
                    }
                    val guardPrimaryUidCheck = (ownerGuard["primaryOwnerUid"] as? String)?.trim()
                    if (guardPrimaryUidCheck.isNullOrEmpty()) {
                        return@synchronized Result.failure(
                            IllegalStateException(
                                "رفض العملية (Fail-Closed): الحقل primaryOwnerUid مفقود في /app_config/owner_guard — تم إيقاف الكتابة لمنع المساس بهوية المالك الأساسي"
                            )
                        )
                    }
                }

                val primaryOwnerUidInGuard = (ownerGuard?.get("primaryOwnerUid") as? String)?.trim()
                val isTargetPrimaryOwner = existingAdminIsPrimary ||
                    (!primaryOwnerUidInGuard.isNullOrEmpty() && primaryOwnerUidInGuard == targetUid)
                val isTargetExistingOwner = isTargetPrimaryOwner ||
                    (existingAdminEnabled && existingAdminRole == "owner") ||
                    existingManagedRole == "owner"

                // 1. Primary Owner protection rules
                if (isTargetPrimaryOwner) {
                    if (!callerIsPrimaryOwner || callerUid != targetUid) {
                        return@synchronized Result.failure(
                            SecurityException("رفض الوصول: لا يملك أي حساب غير المالك الأساسي نفسه تعديل سجل المالك الأساسي (Primary Owner)")
                        )
                    }
                    if (user.isSuspended) {
                        return@synchronized Result.failure(
                            SecurityException("رفض العملية: تمنع قواعد الأمان تعليق حساب المالك الأساسي (Primary Owner)")
                        )
                    }
                    if (targetRoleStr != "owner") {
                        return@synchronized Result.failure(
                            SecurityException("رفض العملية: تمنع قواعد الأمان خفض رتبة المالك الأساسي (Primary Owner)")
                        )
                    }
                    val previousEmail = (existingManaged?.get("email") as? String)?.trim()
                        ?: (existingAdmin?.get("email") as? String)?.trim()
                    if (!previousEmail.isNullOrEmpty() && previousEmail != cleanEmail) {
                        return@synchronized Result.failure(
                            SecurityException("رفض العملية: تمنع قواعد الأمان تغيير البريد الإلكتروني للمالك الأساسي (Primary Owner)")
                        )
                    }
                }

                // 2. Caller RBAC rules
                if (!callerIsOwner) {
                    // Sub-Admin (role == 'admin')
                    if (isTargetPrimaryOwner || isTargetExistingOwner) {
                        return@synchronized Result.failure(
                            SecurityException("رفض الوصول: المشرف الفرعي (Sub-Admin) لا يملك صلاحية تعديل حسابات المالكين")
                        )
                    }
                    val prevRole = existingManagedRole ?: if (existingAdminEnabled) existingAdminRole else "user"
                    if ((prevRole != null && prevRole != "user") || targetRoleStr != "user") {
                        return@synchronized Result.failure(
                            SecurityException("رفض الوصول: المشرف الفرعي (Sub-Admin) مخول فقط بتحديث بيانات المستخدمين العاديين (role='user') ولا يملك تغيير الأدوار الإدارية")
                        )
                    }
                } else if (!callerIsPrimaryOwner) {
                    // Secondary Owner (role == 'owner', isPrimaryOwner == false)
                    if (isTargetPrimaryOwner || isTargetExistingOwner || targetRoleStr == "owner") {
                        return@synchronized Result.failure(
                            SecurityException("رفض الوصول: ترقية أو تعديل أو خفض حسابات المالكين (Owner) محصورة بالمالك الأساسي (Primary Owner) حصراً")
                        )
                    }
                }

                // 3. Synchronize /managed_users/{targetUid}, /admins/{targetUid}, and /app_config/owner_guard atomically
                @Suppress("UNCHECKED_CAST")
                val cleanManagedMap = managedPayload.filterValues { it != null } as Map<String, Any>

                var updatedOwnerGuard: Map<String, Any>? = null
                if (targetRoleStr == "owner" && !isTargetPrimaryOwner) {
                    // Promoting or updating Secondary Owner (requires Primary Owner and valid owner_guard)
                    val currentGuard = ownerGuard
                        ?: return@synchronized Result.failure(
                            IllegalStateException("لا يمكن ترقية مالك ثانوي لأن وثيقة /app_config/owner_guard غير موجودة")
                        )
                    val guardPrimaryUid = (currentGuard["primaryOwnerUid"] as? String)?.trim().orEmpty()
                    val currentOwners = (currentGuard["activeOwnerUids"] as? List<*>)
                        ?.mapNotNull { (it as? String)?.trim()?.takeIf { s -> s.isNotEmpty() } }
                        .orEmpty()
                    val nextOwners = if (targetUid in currentOwners) {
                        currentOwners
                    } else {
                        currentOwners + targetUid
                    }
                    if (nextOwners.size > 5 || nextOwners.firstOrNull() != guardPrimaryUid) {
                        return@synchronized Result.failure(
                            IllegalStateException("تجاوز الحد الأقصى للمالكين في owner_guard (الحد الأقصى 5 مع بقاء المالك الأساسي أولاً)")
                        )
                    }
                    updatedOwnerGuard = LinkedHashMap<String, Any>().apply {
                        put("primaryOwnerUid", guardPrimaryUid)
                        put("activeOwnerUids", nextOwners)
                        put("updatedAtEpochMs", nowMs)
                    }
                } else if (isTargetExistingOwner && !isTargetPrimaryOwner && targetRoleStr != "owner") {
                    // Demoting a Secondary Owner -> must remove targetUid from owner_guard.activeOwnerUids
                    val currentGuard = ownerGuard
                        ?: return@synchronized Result.failure(
                            IllegalStateException("لا يمكن خفض رتبة المالك الثانوي لأن وثيقة /app_config/owner_guard غير موجودة")
                        )
                    val guardPrimaryUid = (currentGuard["primaryOwnerUid"] as? String)?.trim().orEmpty()
                    val currentOwners = (currentGuard["activeOwnerUids"] as? List<*>)
                        ?.mapNotNull { (it as? String)?.trim()?.takeIf { s -> s.isNotEmpty() } }
                        .orEmpty()
                    val nextOwners = currentOwners.filter { it != targetUid }
                    if (nextOwners.isEmpty()) {
                        return@synchronized Result.failure(
                            IllegalStateException("لا يمكن إفراغ قائمة activeOwnerUids في /app_config/owner_guard")
                        )
                    }
                    updatedOwnerGuard = LinkedHashMap<String, Any>().apply {
                        put("primaryOwnerUid", guardPrimaryUid)
                        put("activeOwnerUids", nextOwners)
                        put("updatedAtEpochMs", nowMs)
                    }
                }

                // Apply atomic batch in memory
                inMemoryManagedUsersDocs[targetUid] = cleanManagedMap
                if (targetRoleStr in setOf("owner", "admin", "moderator")) {
                    val adminDoc = LinkedHashMap<String, Any>().apply {
                        put("uid", targetUid)
                        put("email", cleanEmail)
                        put("displayName", cleanDisplayName)
                        put("role", targetRoleStr)
                        put("enabled", true)
                        put("isPrimaryOwner", isTargetPrimaryOwner)
                        put("updatedAtEpochMs", nowMs)
                    }
                    inMemoryAdminDocs[targetUid] = adminDoc
                } else if (callerIsOwner && existingAdmin != null) {
                    inMemoryAdminDocs.remove(targetUid)
                }
                if (updatedOwnerGuard != null) {
                    inMemoryOwnerGuardDoc = updatedOwnerGuard
                }
                Result.success(Unit)
            }
        }

        val db = firestoreOrNull
            ?: return Result.failure(IllegalStateException("Cloud Firestore غير مهيأ"))

        val managedRef = db.collection("managed_users").document(targetUid)
        val adminRef = db.collection("admins").document(targetUid)
        val ownerGuardRef = db.collection("app_config").document("owner_guard")

        return try {
            val existingManagedSnap = managedRef.get(com.google.firebase.firestore.Source.SERVER).await()
            var adminDocReadFailed = false
            val existingAdminSnap = if (callerIsOwner) {
                try {
                    adminRef.get(com.google.firebase.firestore.Source.SERVER).await()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    handleFirestoreError(e, OperationType.GET, adminRef.path)
                    adminDocReadFailed = true
                    null
                }
            } else {
                null
            }
            var ownerGuardReadFailed = false
            val ownerGuardSnap = if (callerIsOwner) {
                try {
                    simulatedOwnerGuardReadFailureForTest?.let { throw it }
                    ownerGuardRef.get(com.google.firebase.firestore.Source.SERVER).await()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    handleFirestoreError(e, OperationType.GET, ownerGuardRef.path)
                    ownerGuardReadFailed = true
                    null
                }
            } else {
                null
            }

            if (callerIsOwner && adminDocReadFailed) {
                return Result.failure(
                    IllegalStateException(
                        "رفض العملية (Fail-Closed): تعذر قراءة وثيقة /admins/$targetUid من الخادم — تم إيقاف الكتابة لمنع مسح علامة المالك الأساسي"
                    )
                )
            }

            val existingAdminIsPrimary = existingAdminSnap?.exists() == true &&
                existingAdminSnap.getBoolean("isPrimaryOwner") == true
            val existingAdminEnabled = existingAdminSnap?.exists() == true &&
                existingAdminSnap.getBoolean("enabled") == true
            val existingAdminRole = existingAdminSnap?.getString("role")?.trim()?.lowercase()
            val existingManagedRole = if (existingManagedSnap.exists()) {
                existingManagedSnap.getString("role")?.trim()?.lowercase()
            } else {
                null
            }
            val involvesOwnerAccount = existingAdminIsPrimary ||
                (existingAdminEnabled && existingAdminRole == "owner") ||
                existingManagedRole == "owner" ||
                targetRoleStr == "owner"

            if (callerIsOwner && involvesOwnerAccount) {
                if (ownerGuardReadFailed || ownerGuardSnap == null || !ownerGuardSnap.exists()) {
                    return Result.failure(
                        IllegalStateException(
                            "رفض العملية (Fail-Closed): تعذر قراءة وثيقة /app_config/owner_guard للتحقق من هوية المالك الأساسي — تم إيقاف الكتابة لمنع خفض أو مسح علامة المالك الأساسي"
                        )
                    )
                }
                val guardPrimaryUidCheck = ownerGuardSnap.getString("primaryOwnerUid")?.trim()
                if (guardPrimaryUidCheck.isNullOrEmpty()) {
                    return Result.failure(
                        IllegalStateException(
                            "رفض العملية (Fail-Closed): الحقل primaryOwnerUid مفقود في /app_config/owner_guard — تم إيقاف الكتابة لمنع المساس بهوية المالك الأساسي"
                        )
                    )
                }
            }

            val primaryOwnerUidInGuard = ownerGuardSnap?.getString("primaryOwnerUid")?.trim()
            val isTargetPrimaryOwner = existingAdminIsPrimary ||
                (!primaryOwnerUidInGuard.isNullOrEmpty() && primaryOwnerUidInGuard == targetUid)
            val isTargetExistingOwner = isTargetPrimaryOwner ||
                (existingAdminEnabled && existingAdminRole == "owner") ||
                existingManagedRole == "owner"

            // 1. Primary Owner protection rules
            if (isTargetPrimaryOwner) {
                if (!callerIsPrimaryOwner || callerUid != targetUid) {
                    return Result.failure(
                        SecurityException("رفض الوصول: لا يملك أي حساب غير المالك الأساسي نفسه تعديل سجل المالك الأساسي (Primary Owner)")
                    )
                }
                if (user.isSuspended) {
                    return Result.failure(
                        SecurityException("رفض العملية: تمنع قواعد الأمان تعليق حساب المالك الأساسي (Primary Owner)")
                    )
                }
                if (targetRoleStr != "owner") {
                    return Result.failure(
                        SecurityException("رفض العملية: تمنع قواعد الأمان خفض رتبة المالك الأساسي (Primary Owner)")
                    )
                }
                val previousEmail = existingManagedSnap.getString("email")?.trim()
                    ?: existingAdminSnap?.getString("email")?.trim()
                if (!previousEmail.isNullOrEmpty() && previousEmail != cleanEmail) {
                    return Result.failure(
                        SecurityException("رفض العملية: تمنع قواعد الأمان تغيير البريد الإلكتروني للمالك الأساسي (Primary Owner)")
                    )
                }
            }

            // 2. Caller RBAC rules
            if (!callerIsOwner) {
                if (isTargetPrimaryOwner || isTargetExistingOwner) {
                    return Result.failure(
                        SecurityException("رفض الوصول: المشرف الفرعي (Sub-Admin) لا يملك صلاحية تعديل حسابات المالكين")
                    )
                }
                val prevRole = existingManagedRole ?: if (existingAdminEnabled) existingAdminRole else "user"
                if ((prevRole != null && prevRole != "user") || targetRoleStr != "user") {
                    return Result.failure(
                        SecurityException("رفض الوصول: المشرف الفرعي (Sub-Admin) مخول فقط بتحديث بيانات المستخدمين العاديين (role='user') ولا يملك تغيير الأدوار الإدارية")
                    )
                }
            } else if (!callerIsPrimaryOwner) {
                if (isTargetPrimaryOwner || isTargetExistingOwner || targetRoleStr == "owner") {
                    return Result.failure(
                        SecurityException("رفض الوصول: ترقية أو تعديل أو خفض حسابات المالكين (Owner) محصورة بالمالك الأساسي (Primary Owner) حصراً")
                    )
                }
            }

            val batch = db.batch()
            @Suppress("UNCHECKED_CAST")
            val cleanManagedMap = managedPayload.filterValues { it != null } as Map<String, Any>
            batch.set(managedRef, cleanManagedMap)

            if (targetRoleStr in setOf("owner", "admin", "moderator")) {
                val adminPayload = LinkedHashMap<String, Any>().apply {
                    put("uid", targetUid)
                    put("email", cleanEmail)
                    put("displayName", cleanDisplayName)
                    put("role", targetRoleStr)
                    put("enabled", true)
                    put("isPrimaryOwner", isTargetPrimaryOwner)
                    put("updatedAtEpochMs", nowMs)
                }
                batch.set(adminRef, adminPayload)
            } else if (callerIsOwner && existingAdminSnap?.exists() == true) {
                batch.delete(adminRef)
            }

            if (targetRoleStr == "owner" && !isTargetPrimaryOwner) {
                if (ownerGuardSnap == null || !ownerGuardSnap.exists()) {
                    return Result.failure(
                        IllegalStateException("لا يمكن ترقية مالك ثانوي لأن وثيقة /app_config/owner_guard غير موجودة")
                    )
                }
                val guardPrimaryUid = ownerGuardSnap.getString("primaryOwnerUid")?.trim().orEmpty()
                val currentOwners = (ownerGuardSnap.get("activeOwnerUids") as? List<*>)
                    ?.mapNotNull { (it as? String)?.trim()?.takeIf { s -> s.isNotEmpty() } }
                    .orEmpty()
                val nextOwners = if (targetUid in currentOwners) {
                    currentOwners
                } else {
                    currentOwners + targetUid
                }
                if (nextOwners.size > 5 || nextOwners.firstOrNull() != guardPrimaryUid) {
                    return Result.failure(
                        IllegalStateException("تجاوز الحد الأقصى للمالكين في owner_guard (الحد الأقصى 5 مع بقاء المالك الأساسي أولاً)")
                    )
                }
                val guardPayload = LinkedHashMap<String, Any>().apply {
                    put("primaryOwnerUid", guardPrimaryUid)
                    put("activeOwnerUids", nextOwners)
                    put("updatedAtEpochMs", nowMs)
                }
                batch.set(ownerGuardRef, guardPayload)
            } else if (isTargetExistingOwner && !isTargetPrimaryOwner && targetRoleStr != "owner") {
                if (ownerGuardSnap == null || !ownerGuardSnap.exists()) {
                    return Result.failure(
                        IllegalStateException("لا يمكن خفض رتبة المالك الثانوي لأن وثيقة /app_config/owner_guard غير موجودة")
                    )
                }
                val guardPrimaryUid = ownerGuardSnap.getString("primaryOwnerUid")?.trim().orEmpty()
                val currentOwners = (ownerGuardSnap.get("activeOwnerUids") as? List<*>)
                    ?.mapNotNull { (it as? String)?.trim()?.takeIf { s -> s.isNotEmpty() } }
                    .orEmpty()
                val nextOwners = currentOwners.filter { it != targetUid }
                if (nextOwners.isEmpty() || nextOwners.firstOrNull() != guardPrimaryUid) {
                    return Result.failure(
                        IllegalStateException("لا يمكن إفراغ قائمة activeOwnerUids أو إزالة المالك الأساسي من /app_config/owner_guard")
                    )
                }
                val guardPayload = LinkedHashMap<String, Any>().apply {
                    put("primaryOwnerUid", guardPrimaryUid)
                    put("activeOwnerUids", nextOwners)
                    put("updatedAtEpochMs", nowMs)
                }
                batch.set(ownerGuardRef, guardPayload)
            }

            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, managedRef.path)
            Result.failure(e)
        }
    }

    /**
     * Validates a `/app_config/public_status` document map against `match /app_config/public_status`
     * in `firestore.rules` (lines 1325–1345).
     */
    fun validatePublicStatusDocAgainstRules(
        data: Map<String, Any?>
    ): Result<Unit> {
        if (!data.keys.containsAll(REQUIRED_PUBLIC_STATUS_KEYS)) {
            val missing = REQUIRED_PUBLIC_STATUS_KEYS - data.keys
            return Result.failure(
                IllegalArgumentException("حقول إلزامية مفقودة في /app_config/public_status: $missing")
            )
        }
        if (!ALLOWED_PUBLIC_STATUS_KEYS.containsAll(data.keys)) {
            val extra = data.keys - ALLOWED_PUBLIC_STATUS_KEYS
            return Result.failure(
                IllegalArgumentException("حقول غير مسموحة في /app_config/public_status: $extra")
            )
        }
        if (data["maintenanceMode"] !is Boolean) {
            return Result.failure(IllegalArgumentException("حقل maintenanceMode يجب أن يكون منطقياً (bool)"))
        }
        if (data["forceUpdateRequired"] !is Boolean) {
            return Result.failure(IllegalArgumentException("حقل forceUpdateRequired يجب أن يكون منطقياً (bool)"))
        }
        val minVersion = data["minSupportedVersion"] as? String
        if (minVersion == null || minVersion.isEmpty() || minVersion.length > 30) {
            return Result.failure(
                IllegalArgumentException("حقل minSupportedVersion يجب أن يكون نصاً غير فارغ حتى 30 حرفاً")
            )
        }
        val banner = data["announcementBanner"] as? String
        if (banner == null || banner.length > 500) {
            return Result.failure(
                IllegalArgumentException("حقل announcementBanner يجب أن يكون نصاً لا يتجاوز 500 حرف")
            )
        }
        if ("catalogUpdatedAtEpochMs" in data && data["catalogUpdatedAtEpochMs"] != null) {
            val catTs = readIntegralLongExact(data["catalogUpdatedAtEpochMs"])
            if (catTs == null || catTs < 0L) {
                return Result.failure(
                    IllegalArgumentException("حقل catalogUpdatedAtEpochMs يجب أن يكون عدداً صحيحاً غير سالب")
                )
            }
        }
        val updatedAt = readIntegralLongExact(data["updatedAtEpochMs"])
        if (updatedAt == null || updatedAt < 0L) {
            return Result.failure(
                IllegalArgumentException("حقل updatedAtEpochMs في public_status يجب أن يكون عدداً صحيحاً غير سالب")
            )
        }
        if ("updatedByUid" in data && data["updatedByUid"] != null) {
            val byUid = data["updatedByUid"] as? String
            if (byUid == null || byUid.length > 128) {
                return Result.failure(
                    IllegalArgumentException("حقل updatedByUid في public_status يتجاوز 128 حرفاً أو غير صالح")
                )
            }
        }
        return Result.success(Unit)
    }

    /**
     * Validates a `/app_config/admin_settings` document map against `match /app_config/admin_settings`
     * in `firestore.rules` (lines 1347–1380).
     */
    fun validateAdminSettingsDocAgainstRules(
        data: Map<String, Any?>
    ): Result<Unit> {
        if (!data.keys.containsAll(REQUIRED_ADMIN_SETTINGS_KEYS)) {
            val missing = REQUIRED_ADMIN_SETTINGS_KEYS - data.keys
            return Result.failure(
                IllegalArgumentException("حقول إلزامية مفقودة في /app_config/admin_settings: $missing")
            )
        }
        if (!ALLOWED_ADMIN_SETTINGS_KEYS.containsAll(data.keys)) {
            val extra = data.keys - ALLOWED_ADMIN_SETTINGS_KEYS
            return Result.failure(
                IllegalArgumentException("حقول غير مسموحة في /app_config/admin_settings: $extra")
            )
        }
        val monthlyPrice = (data["monthlyPriceUsd"] as? Number)?.toDouble()
        if (data["monthlyPriceUsd"] is Boolean || monthlyPrice == null || monthlyPrice.isNaN() || monthlyPrice.isInfinite() || monthlyPrice < 0.0) {
            return Result.failure(
                IllegalArgumentException("حقل monthlyPriceUsd يجب أن يكون رقماً غير سالب")
            )
        }
        val annualPrice = (data["annualPriceUsd"] as? Number)?.toDouble()
        if (data["annualPriceUsd"] is Boolean || annualPrice == null || annualPrice.isNaN() || annualPrice.isInfinite() || annualPrice < 0.0) {
            return Result.failure(
                IllegalArgumentException("حقل annualPriceUsd يجب أن يكون رقماً غير سالب")
            )
        }
        val freeTrialDays = readIntegralLongExact(data["freeTrialDays"])
        if (freeTrialDays == null || freeTrialDays < 0L) {
            return Result.failure(
                IllegalArgumentException("حقل freeTrialDays يجب أن يكون عدداً صحيحاً غير سالب")
            )
        }
        if (data["premiumAdFreeEnabled"] !is Boolean) {
            return Result.failure(IllegalArgumentException("حقل premiumAdFreeEnabled يجب أن يكون منطقياً (bool)"))
        }
        if (data["premiumUltraHdEnabled"] !is Boolean) {
            return Result.failure(IllegalArgumentException("حقل premiumUltraHdEnabled يجب أن يكون منطقياً (bool)"))
        }
        if ("premiumEarlyAccessEnabled" in data && data["premiumEarlyAccessEnabled"] != null && data["premiumEarlyAccessEnabled"] !is Boolean) {
            return Result.failure(IllegalArgumentException("حقل premiumEarlyAccessEnabled يجب أن يكون منطقياً (bool)"))
        }
        if ("premiumOfflineDownloadEnabled" in data && data["premiumOfflineDownloadEnabled"] != null && data["premiumOfflineDownloadEnabled"] !is Boolean) {
            return Result.failure(IllegalArgumentException("حقل premiumOfflineDownloadEnabled يجب أن يكون منطقياً (bool)"))
        }
        if ("vipBadgeLabel" in data && data["vipBadgeLabel"] != null && data["vipBadgeLabel"] !is String) {
            return Result.failure(IllegalArgumentException("حقل vipBadgeLabel يجب أن يكون نصاً"))
        }
        if (data["adsEnabled"] !is Boolean) {
            return Result.failure(IllegalArgumentException("حقل adsEnabled يجب أن يكون منطقياً (bool)"))
        }
        if (data["bannerAdsEnabled"] !is Boolean) {
            return Result.failure(IllegalArgumentException("حقل bannerAdsEnabled يجب أن يكون منطقياً (bool)"))
        }
        if (data["preRollVideoAdsEnabled"] !is Boolean) {
            return Result.failure(IllegalArgumentException("حقل preRollVideoAdsEnabled يجب أن يكون منطقياً (bool)"))
        }
        val freq = readIntegralLongExact(data["interstitialFrequencyEpisodes"])
        if (freq == null || freq < 1L) {
            return Result.failure(
                IllegalArgumentException("حقل interstitialFrequencyEpisodes يجب أن يكون عدداً صحيحاً (>= 1)")
            )
        }
        if ("adNetworkProviderLabel" in data && data["adNetworkProviderLabel"] != null && data["adNetworkProviderLabel"] !is String) {
            return Result.failure(IllegalArgumentException("حقل adNetworkProviderLabel يجب أن يكون نصاً"))
        }
        val updatedAt = readIntegralLongExact(data["updatedAtEpochMs"])
        if (updatedAt == null) {
            return Result.failure(
                IllegalArgumentException("حقل updatedAtEpochMs في admin_settings يجب أن يكون عدداً صحيحاً")
            )
        }
        if ("updatedByUid" in data && data["updatedByUid"] != null) {
            val byUid = data["updatedByUid"] as? String
            if (byUid == null || byUid.length > 128) {
                return Result.failure(
                    IllegalArgumentException("حقل updatedByUid في admin_settings يتجاوز 128 حرفاً أو غير صالح")
                )
            }
        }
        return Result.success(Unit)
    }

    private fun buildPublicStatusPayload(
        adsAndSettingsConfig: AppAdsAndSettingsConfig,
        adminUid: String,
        nowEpochMs: Long,
        existingPublicStatusDoc: Map<String, Any?>?
    ): Map<String, Any> {
        val payload = LinkedHashMap<String, Any>()
        payload["maintenanceMode"] = adsAndSettingsConfig.maintenanceMode
        payload["forceUpdateRequired"] = adsAndSettingsConfig.forceUpdateRequired
        payload["minSupportedVersion"] = adsAndSettingsConfig.minSupportedVersion.trim()
        payload["announcementBanner"] = adsAndSettingsConfig.announcementBanner.trim()
        val existingCatalogTs = readIntegralLongExact(existingPublicStatusDoc?.get("catalogUpdatedAtEpochMs"))
        if (existingCatalogTs != null && existingCatalogTs >= 0L) {
            payload["catalogUpdatedAtEpochMs"] = existingCatalogTs
        }
        payload["updatedAtEpochMs"] = nowEpochMs
        payload["updatedByUid"] = adminUid
        return payload
    }

    private fun buildAdminSettingsPayload(
        subscriptionConfig: SubscriptionPlanConfig,
        adsAndSettingsConfig: AppAdsAndSettingsConfig,
        primaryOwnerUid: String,
        nowEpochMs: Long
    ): Map<String, Any> {
        val payload = LinkedHashMap<String, Any>()
        payload["monthlyPriceUsd"] = subscriptionConfig.monthlyPriceUsd
        payload["annualPriceUsd"] = subscriptionConfig.annualPriceUsd
        payload["freeTrialDays"] = subscriptionConfig.freeTrialDays.toLong()
        payload["premiumAdFreeEnabled"] = subscriptionConfig.premiumAdFreeEnabled
        payload["premiumUltraHdEnabled"] = subscriptionConfig.premiumUltraHdEnabled
        payload["premiumEarlyAccessEnabled"] = subscriptionConfig.premiumEarlyAccessEnabled
        payload["premiumOfflineDownloadEnabled"] = subscriptionConfig.premiumOfflineDownloadEnabled
        payload["vipBadgeLabel"] = subscriptionConfig.vipBadgeLabel.trim()
        payload["adsEnabled"] = adsAndSettingsConfig.adsEnabled
        payload["bannerAdsEnabled"] = adsAndSettingsConfig.bannerAdsEnabled
        payload["preRollVideoAdsEnabled"] = adsAndSettingsConfig.preRollVideoAdsEnabled
        payload["interstitialFrequencyEpisodes"] = adsAndSettingsConfig.interstitialFrequencyEpisodes.toLong()
        payload["adNetworkProviderLabel"] = adsAndSettingsConfig.adNetworkProviderLabel.trim()
        payload["updatedAtEpochMs"] = nowEpochMs
        payload["updatedByUid"] = primaryOwnerUid
        return payload
    }

    /**
     * Saves public operational status to `/app_config/public_status` (`isAdmin()` in `firestore.rules`).
     * Never writes any pricing or advertising fields to `/app_config/public_status`.
     */
    suspend fun adminSavePublicAppStatusInFirestore(
        adsAndSettingsConfig: AppAdsAndSettingsConfig,
        rawPayloadOverrideForTest: Map<String, Any?>? = null
    ): Result<Unit> {
        val adminUid = requireVerifiedAdminUid().getOrElse { return Result.failure(it) }
        val nowMs = simulatedServerNowEpochMsOverride ?: System.currentTimeMillis()

        if (isRobolectricWithoutEmulatorEnv) {
            simulatedAppConfigWriteFailureForTest?.let { return Result.failure(it) }
            val existingDoc = getStoredPublicStatusDocument()
            val candidate = rawPayloadOverrideForTest
                ?: buildPublicStatusPayload(adsAndSettingsConfig, adminUid, nowMs, existingDoc)
            validatePublicStatusDocAgainstRules(candidate).getOrElse { return Result.failure(it) }
            @Suppress("UNCHECKED_CAST")
            synchronized(inMemoryFirestoreLock) {
                inMemoryPublicStatusDoc = (candidate as Map<String, Any>).toMap()
            }
            return Result.success(Unit)
        }

        val db = firestoreOrNull
            ?: return Result.failure(IllegalStateException("Cloud Firestore غير مهيأ"))
        val docRef = db.collection("app_config").document("public_status")
        return try {
            val existingSnap = runCatching { docRef.get().await() }.getOrNull()
            val existingData = if (existingSnap != null && existingSnap.exists()) existingSnap.data else null
            val candidate = rawPayloadOverrideForTest
                ?: buildPublicStatusPayload(adsAndSettingsConfig, adminUid, nowMs, existingData)
            validatePublicStatusDocAgainstRules(candidate).getOrElse { return Result.failure(it) }
            docRef.set(candidate).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    /**
     * Saves administrative monetization & advertising settings to `/app_config/admin_settings`
     * (`isCallerPrimaryOwner()` in `firestore.rules`).
     * Strictly requires the caller to be the verified Primary Owner.
     */
    suspend fun adminSaveAdminSettingsInFirestore(
        subscriptionConfig: SubscriptionPlanConfig,
        adsAndSettingsConfig: AppAdsAndSettingsConfig,
        rawPayloadOverrideForTest: Map<String, Any?>? = null
    ): Result<Unit> {
        val primaryOwnerUid = requireVerifiedPrimaryOwnerUid().getOrElse { return Result.failure(it) }
        val nowMs = simulatedServerNowEpochMsOverride ?: System.currentTimeMillis()
        val candidate = rawPayloadOverrideForTest
            ?: buildAdminSettingsPayload(subscriptionConfig, adsAndSettingsConfig, primaryOwnerUid, nowMs)
        validateAdminSettingsDocAgainstRules(candidate).getOrElse { return Result.failure(it) }

        if (isRobolectricWithoutEmulatorEnv) {
            simulatedAppConfigWriteFailureForTest?.let { return Result.failure(it) }
            @Suppress("UNCHECKED_CAST")
            synchronized(inMemoryFirestoreLock) {
                inMemoryAdminSettingsDoc = (candidate as Map<String, Any>).toMap()
            }
            return Result.success(Unit)
        }

        val db = firestoreOrNull
            ?: return Result.failure(IllegalStateException("Cloud Firestore غير مهيأ"))
        val docRef = db.collection("app_config").document("admin_settings")
        return try {
            docRef.set(candidate).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    /**
     * Atomically writes both `/app_config/public_status` and `/app_config/admin_settings` in a single
     * `WriteBatch` strictly when the caller is the verified Primary Owner (`isCallerPrimaryOwner()`).
     * Never bundles a forbidden operation into a batch for non-primary admins.
     */
    suspend fun adminSaveBothAppConfigsInFirestore(
        subscriptionConfig: SubscriptionPlanConfig,
        adsAndSettingsConfig: AppAdsAndSettingsConfig
    ): Result<Unit> {
        val primaryOwnerUid = requireVerifiedPrimaryOwnerUid().getOrElse { return Result.failure(it) }
        val nowMs = simulatedServerNowEpochMsOverride ?: System.currentTimeMillis()

        if (isRobolectricWithoutEmulatorEnv) {
            simulatedAppConfigWriteFailureForTest?.let { return Result.failure(it) }
            val existingPublic = getStoredPublicStatusDocument()
            val publicPayload = buildPublicStatusPayload(adsAndSettingsConfig, primaryOwnerUid, nowMs, existingPublic)
            val adminPayload = buildAdminSettingsPayload(subscriptionConfig, adsAndSettingsConfig, primaryOwnerUid, nowMs)
            validatePublicStatusDocAgainstRules(publicPayload).getOrElse { return Result.failure(it) }
            validateAdminSettingsDocAgainstRules(adminPayload).getOrElse { return Result.failure(it) }
            synchronized(inMemoryFirestoreLock) {
                inMemoryPublicStatusDoc = publicPayload.toMap()
                inMemoryAdminSettingsDoc = adminPayload.toMap()
            }
            return Result.success(Unit)
        }

        val db = firestoreOrNull
            ?: return Result.failure(IllegalStateException("Cloud Firestore غير مهيأ"))
        val publicRef = db.collection("app_config").document("public_status")
        val adminRef = db.collection("app_config").document("admin_settings")
        return try {
            val existingSnap = runCatching { publicRef.get().await() }.getOrNull()
            val existingPublic = if (existingSnap != null && existingSnap.exists()) existingSnap.data else null
            val publicPayload = buildPublicStatusPayload(adsAndSettingsConfig, primaryOwnerUid, nowMs, existingPublic)
            val adminPayload = buildAdminSettingsPayload(subscriptionConfig, adsAndSettingsConfig, primaryOwnerUid, nowMs)
            validatePublicStatusDocAgainstRules(publicPayload).getOrElse { return Result.failure(it) }
            validateAdminSettingsDocAgainstRules(adminPayload).getOrElse { return Result.failure(it) }
            val batch = db.batch()
            batch.set(publicRef, publicPayload)
            batch.set(adminRef, adminPayload)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "app_config/public_status+admin_settings")
            Result.failure(e)
        }
    }

    /**
     * Backward-compatible entry point that delegates to the separated `/app_config/public_status`
     * and `/app_config/admin_settings` documents (never writing to the blocked `/app_config/global_settings` path).
     */
    suspend fun adminSaveGlobalAppConfigInFirestore(
        subscriptionConfig: SubscriptionPlanConfig,
        adsAndSettingsConfig: AppAdsAndSettingsConfig
    ): Result<Unit> {
        return adminSaveBothAppConfigsInFirestore(
            subscriptionConfig = subscriptionConfig,
            adsAndSettingsConfig = adsAndSettingsConfig
        )
    }

    /**
     * Multi-stage Native Android Google Sign-In linked directly to Firebase Authentication
     * via `GoogleAuthProvider.getCredential(googleIdToken, null)` and `FirebaseAuth.signInWithCredential`.
     *
     * Root Cause of `TYPE_NO_CREDENTIAL / No credentials available` when a Google account exists on the phone:
     * - On Android 14+ (API 34+), `CredentialManager.create(context).getCredential(...)` routes requests
     *   through the Android OS system service (`CredentialProviderFrameworkImpl`) instead of
     *   `CredentialProviderPlayServicesImpl`.
     * - When the phone's system Credential Provider setting (`Settings > Passwords & accounts`) has a
     *   non-Google provider selected (e.g. Samsung Pass, Xiaomi Passwords, Honor, or None) or has not
     *   bridged `TYPE_GOOGLE_ID_TOKEN_CREDENTIAL`, the OS framework immediately returns
     *   `NoCredentialException (TYPE_NO_CREDENTIAL: No credentials available)` without ever invoking
     *   Google Play Services (`com.google.android.gms`) — even when `filterByAuthorizedAccounts = false`!
     *
     * Reliable 4-Stage Architecture:
     * 1. **Stage 1 (Direct Google Play Services Explicit Account Chooser via `CredentialProviderPlayServicesImpl` + `GetSignInWithGoogleOption`)**:
     *    Explicitly opens the Google Play Services Account Chooser UI (`GetSignInWithGoogleOption`)
     *    directly via `CredentialProviderPlayServicesImpl(activity)`, bypassing the Android 14+ OS
     *    `CredentialProviderFrameworkImpl` so all Google accounts on the phone are always shown!
     * 2. **Stage 2 (Direct Google Play Services `GetGoogleIdOption(filterByAuthorizedAccounts = false)`)**:
     *    If Stage 1 fails, invokes `CredentialProviderPlayServicesImpl(activity)` directly with
     *    `GetGoogleIdOption(filterByAuthorizedAccounts = false, autoSelectEnabled = false, serverClientId = clientId)`.
     * 3. **Stage 3 (`CredentialManager` with `GetGoogleIdOption(filterByAuthorizedAccounts = false)` & `GetSignInWithGoogleOption`)**:
     *    Standard `CredentialManager` fallback if direct Play Services provider is unavailable.
     * 4. **Stage 4 (`FirebaseAuth.signInWithCredential`)**:
     *    Exchanges the verified `googleIdToken` with Firebase Authentication and returns the real `FirebaseUser`.
     */
    fun signInWithGoogle(
        activityContext: Context,
        scope: CoroutineScope,
        onSuccess: (FirebaseUser) -> Unit,
        onError: (String) -> Unit
    ) {
        val context = activityContext
        val clientId = resolveWebClientId(context)

        if (clientId.isEmpty()) {
            onError("خطأ إعدادات OAuth (الرمز: MISSING_WEB_CLIENT_ID): تعذر قراءة default_web_client_id من google-services.json.")
            return
        }

        val activity = findActivity(context)
        if (activity == null) {
            onError("خطأ واجهة النظام (الرمز: NO_ACTIVE_ACTIVITY): يتطلب تسجيل الدخول عبر Google واجهة Activity نشطة.")
            return
        }

        val runtimeSha1 = getApkSigningSha1(activity)
        val runtimeSha256 = getApkSigningSha256(activity)
        val clientPrefix = clientId.substringBefore(".").take(22)
        Log.i(
            TAG,
            "Starting Google Sign-In: pkg=${activity.packageName}, project=drama-plus66, " +
                "serverClientIdPrefix=${clientPrefix}..., sha1=$runtimeSha1, sha256=$runtimeSha256"
        )

        val credentialManager = CredentialManager.create(activity)
        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(false)
            .setAutoSelectEnabled(false)
            .setServerClientId(clientId)
            .build()
        val googleIdRequest = GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()

        val signInWithGoogleOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId)
            .build()
        val signInWithGoogleRequest = GetCredentialRequest.Builder()
            .addCredentialOption(signInWithGoogleOption)
            .build()

        scope.launch {
            val startTimeMs = System.currentTimeMillis()
            val stageDiagnostics = mutableListOf<String>()
            var primaryException: Throwable? = null

            try {
                // IMPORTANT: Do NOT call clearCredentialState() before sign-in!
                // Calling clearCredentialState() invokes Identity.getSignInClient(activity).signOut(),
                // which forces Google Play Services One Tap into signed-out/cooldown state and directly
                // triggers "16: [16] Account reauth failed." on subsequent beginSignIn requests.
                val googleIdToken = acquireGoogleIdTokenReliably(
                    activity = activity,
                    webClientId = clientId,
                    credentialManager = credentialManager,
                    googleIdRequest = googleIdRequest,
                    signInWithGoogleRequest = signInWithGoogleRequest,
                    stageDiagnostics = stageDiagnostics,
                    onPrimaryException = { err ->
                        if (primaryException == null ||
                            ERROR_CODE_REGEX.containsMatchIn(err.message.orEmpty())
                        ) {
                            primaryException = err
                        }
                    }
                )

                if (googleIdToken.isNullOrBlank()) {
                    onError(
                        "خطأ بيانات الاعتماد (الرمز: EMPTY_GOOGLE_ID_TOKEN): لم يتم إرجاع Google ID Token صالح من حساب Google المختار."
                    )
                    return@launch
                }

                Log.i(
                    TAG,
                    "Google ID Token acquired successfully (tokenLength=${googleIdToken.length}); " +
                        "calling FirebaseAuth.signInWithCredential"
                )

                val authCredential = GoogleAuthProvider.getCredential(googleIdToken, null)
                val auth = authOrNull ?: Firebase.auth
                val authResult = auth.signInWithCredential(authCredential).await()
                val user = authResult.user ?: auth.currentUser
                if (user != null) {
                    synchronized(adminVerificationStateLock) {
                        verificationEpoch.incrementAndGet()
                        lastKnownActiveAuthUid = user.uid.trim().takeIf { it.isNotEmpty() }
                    }
                    Log.i(TAG, "FirebaseAuth.signInWithCredential succeeded: uid=${user.uid}")
                    onSuccess(user)
                } else {
                    onError("خطأ مصادقة Firebase (الرمز: NULL_FIREBASE_USER): لم يتم إرجاع بيانات المستخدم من FirebaseAuth.signInWithCredential.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val elapsedMs = System.currentTimeMillis() - startTimeMs
                val formattedError = formatGoogleSignInError(
                    exception = e,
                    primaryException = primaryException,
                    elapsedMs = elapsedMs,
                    context = activity,
                    stageDiagnostics = stageDiagnostics
                )
                Log.e(TAG, "Google Sign-In failed after all stages: $formattedError", e)
                onError(formattedError)
            }
        }
    }

    /**
     * Executes multi-stage Google ID Token acquisition:
     * 1. **Stage 1 (`PlayServicesDirect:GetGoogleIdOption(filterByAuthorizedAccounts = false)`)**:
     *    Requests a Google ID token directly from Google Play Services for any Google account on the device
     *    without prior `clearCredentialState()`, preventing artificial `16: [16] Account reauth failed.` errors.
     * 2. **Stage 2 (`PlayServicesDirect:GetSignInWithGoogleOption`)**:
     *    Explicitly opens the Google Play Services Account Chooser UI (`GetSignInWithGoogleOption`).
     * 3. **Stage 3 (`GoogleSignInClient:SignInHubActivity`)**:
     *    When GIS (`Identity.getSignInClient`) fails with `[16] Account reauth failed`, `[28444] Developer console is not set up correctly`,
     *    or `TYPE_NO_CREDENTIAL`, launches the full interactive Google Play Services `SignInHubActivity`
     *    (`GoogleSignIn.getClient(activity, gso).signInIntent`), which supports interactive account selection
     *    and full OAuth consent/re-authentication.
     * 4. **Stage 4 (`CredentialManager.getCredential`)**:
     *    Standard Jetpack CredentialManager fallback.
     */
    private suspend fun acquireGoogleIdTokenReliably(
        activity: Activity,
        webClientId: String,
        credentialManager: CredentialManager,
        googleIdRequest: GetCredentialRequest,
        signInWithGoogleRequest: GetCredentialRequest,
        stageDiagnostics: MutableList<String>,
        onPrimaryException: (Throwable) -> Unit
    ): String? {
        var lastError: Exception? = null

        // Stage 1: Direct Google Play Services GetGoogleIdOption(filterByAuthorizedAccounts=false)
        try {
            Log.i(TAG, "Stage 1: Requesting GetGoogleIdOption(filterByAuthorizedAccounts=false) via CredentialProviderPlayServicesImpl")
            val response = getCredentialViaPlayServicesDirect(activity, googleIdRequest)
            val token = extractIdTokenFromCredentialResponse(response)
            if (!token.isNullOrBlank()) return token
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            lastError = e
            onPrimaryException(e)
            val errType = (e as? GetCredentialException)?.type ?: e.javaClass.simpleName
            stageDiagnostics.add("Stage1[PlayServicesGoogleId]: $errType (${e.message})")
            Log.w(TAG, "Stage 1 PlayServicesGoogleId failed: type=$errType, msg=${e.message}")
        }

        // Stage 2: Direct Google Play Services Explicit Account Chooser (GetSignInWithGoogleOption)
        try {
            Log.i(TAG, "Stage 2: Launching explicit Google Account Chooser via CredentialProviderPlayServicesImpl(GetSignInWithGoogleOption)")
            val response = getCredentialViaPlayServicesDirect(activity, signInWithGoogleRequest)
            val token = extractIdTokenFromCredentialResponse(response)
            if (!token.isNullOrBlank()) return token
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (lastError == null || e !is GetCredentialCancellationException) {
                lastError = e
            }
            onPrimaryException(e)
            val errType = (e as? GetCredentialException)?.type ?: e.javaClass.simpleName
            stageDiagnostics.add("Stage2[PlayServicesChooser]: $errType (${e.message})")
            Log.w(TAG, "Stage 2 PlayServicesChooser failed: type=$errType, msg=${e.message}")
        }

        // Stage 3: Full Interactive GoogleSignInClient (SignInHubActivity)
        // Resolves "16: [16] Account reauth failed." (which occurs when GIS One Tap requires interactive
        // OAuth consent/re-verification) and bypasses stale GIS One Tap [28444] caches.
        if (activity is ComponentActivity) {
            try {
                Log.i(TAG, "Stage 3: Launching full interactive GoogleSignInClient (SignInHubActivity) for explicit account selection & OAuth consent")
                val token = getIdTokenViaGoogleSignInActivity(activity, webClientId)
                if (!token.isNullOrBlank()) return token
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (lastError == null || e is ApiException) {
                    lastError = e
                }
                onPrimaryException(e)
                val errLabel = if (e is ApiException) "ApiException(${e.statusCode})" else e.javaClass.simpleName
                stageDiagnostics.add("Stage3[GoogleSignInHub]: $errLabel (${e.message})")
                Log.w(TAG, "Stage 3 GoogleSignInHub failed: type=$errLabel, msg=${e.message}")
            }
        }

        // Stage 4: Standard CredentialManager fallback
        try {
            Log.i(TAG, "Stage 4: Requesting GetGoogleIdOption(filterByAuthorizedAccounts=false) via CredentialManager")
            val response = credentialManager.getCredential(activity, googleIdRequest)
            val token = extractIdTokenFromCredentialResponse(response)
            if (!token.isNullOrBlank()) return token
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val errType = (e as? GetCredentialException)?.type ?: e.javaClass.simpleName
            stageDiagnostics.add("Stage4[CredentialManager]: $errType (${e.message})")
            Log.w(TAG, "Stage 4 CredentialManager failed: type=$errType, msg=${e.message}")
            throw lastError ?: e
        }

        if (lastError != null) throw lastError
        return null
    }

    /**
     * Launches Google Play Services' interactive `SignInHubActivity` via `GoogleSignInClient`
     * to explicitly display the Google account chooser and complete any required OAuth consent
     * or account re-authentication (`[16] Account reauth failed`), returning the verified ID token.
     */
    @Suppress("DEPRECATION")
    private suspend fun getIdTokenViaGoogleSignInActivity(
        activity: ComponentActivity,
        webClientId: String
    ): String? {
        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestIdToken(webClientId)
            .requestEmail()
            .requestProfile()
            .build()
        val googleSignInClient = GoogleSignIn.getClient(activity, gso)

        // Sign out any cached GoogleSignInClient selection so the Account Picker dialog always appears explicitly
        runCatching { googleSignInClient.signOut().await() }

        val resultIntent: Intent? = suspendCancellableCoroutine { cont ->
            val key = "drama_plus_google_signin_${UUID.randomUUID()}"
            var launcher: ActivityResultLauncher<Intent>? = null
            launcher = activity.activityResultRegistry.register(
                key,
                ActivityResultContracts.StartActivityForResult()
            ) { activityResult ->
                runCatching { launcher?.unregister() }
                if (cont.isActive) {
                    cont.resume(activityResult.data)
                }
            }
            cont.invokeOnCancellation {
                runCatching { launcher?.unregister() }
            }
            try {
                launcher.launch(googleSignInClient.signInIntent)
            } catch (e: Exception) {
                runCatching { launcher.unregister() }
                if (cont.isActive) {
                    cont.resumeWithException(e)
                }
            }
        }

        val task = GoogleSignIn.getSignedInAccountFromIntent(resultIntent)
        val account = task.getResult(ApiException::class.java)
        return account?.idToken
    }

    /**
     * Invokes `CredentialProviderPlayServicesImpl` directly from `androidx.credentials:credentials-play-services-auth`,
     * bypassing the Android 14+ (API 34+) OS `CredentialProviderFrameworkImpl` service when the OS
     * credential provider setting would otherwise fail with `TYPE_NO_CREDENTIAL: No credentials available`.
     */
    private suspend fun getCredentialViaPlayServicesDirect(
        activity: Activity,
        request: GetCredentialRequest
    ): GetCredentialResponse = suspendCancellableCoroutine { cont ->
        val cancellationSignal = CancellationSignal()
        cont.invokeOnCancellation {
            runCatching { cancellationSignal.cancel() }
        }
        try {
            val provider = CredentialProviderPlayServicesImpl(activity)
            val mainExecutor = ContextCompat.getMainExecutor(activity)
            provider.onGetCredential(
                activity,
                request,
                cancellationSignal,
                mainExecutor,
                object : CredentialManagerCallback<GetCredentialResponse, GetCredentialException> {
                    override fun onResult(result: GetCredentialResponse) {
                        if (cont.isActive) {
                            cont.resume(result)
                        }
                    }

                    override fun onError(e: GetCredentialException) {
                        if (cont.isActive) {
                            cont.resumeWithException(e)
                        }
                    }
                }
            )
        } catch (e: Exception) {
            if (cont.isActive) {
                cont.resumeWithException(e)
            }
        }
    }

    private suspend fun clearPlayServicesCredentialStateDirect(context: Context) =
        suspendCancellableCoroutine<Unit> { cont ->
            val cancellationSignal = CancellationSignal()
            cont.invokeOnCancellation {
                runCatching { cancellationSignal.cancel() }
            }
            try {
                val provider = CredentialProviderPlayServicesImpl(context)
                val mainExecutor = ContextCompat.getMainExecutor(context)
                provider.onClearCredential(
                    ClearCredentialStateRequest(),
                    cancellationSignal,
                    mainExecutor,
                    object : CredentialManagerCallback<Void?, androidx.credentials.exceptions.ClearCredentialException> {
                        override fun onResult(result: Void?) {
                            if (cont.isActive) cont.resume(Unit)
                        }

                        override fun onError(e: androidx.credentials.exceptions.ClearCredentialException) {
                            if (cont.isActive) cont.resume(Unit)
                        }
                    }
                )
            } catch (_: Throwable) {
                if (cont.isActive) cont.resume(Unit)
            }
        }

    private fun extractIdTokenFromCredentialResponse(response: GetCredentialResponse): String? {
        val credential = response.credential
        return when {
            credential is CustomCredential &&
                (credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL ||
                    credential is GoogleIdTokenCredential) -> {
                GoogleIdTokenCredential.createFrom(credential.data).idToken
            }
            credential is GoogleIdTokenCredential -> credential.idToken
            else -> null
        }
    }

    /**
     * Produces a transparent Arabic diagnostic error message with the exact error code, exception
     * type, raw message, and runtime APK SHA-1/SHA-256 fingerprint without exposing secret tokens.
     * Never hides errors behind a generic cancellation message.
     */
    fun formatGoogleSignInError(
        exception: Throwable,
        primaryException: Throwable? = null,
        elapsedMs: Long = 0L,
        context: Context? = appContext,
        stageDiagnostics: List<String> = emptyList()
    ): String {
        val rootException = when {
            exception is ApiException && exception.statusCode != 12501 -> exception
            primaryException != null &&
                ERROR_CODE_REGEX.containsMatchIn(primaryException.message.orEmpty()) -> primaryException
            exception !is GetCredentialCancellationException &&
                ERROR_CODE_REGEX.containsMatchIn(exception.message.orEmpty()) -> exception
            primaryException != null &&
                primaryException !is GetCredentialCancellationException &&
                exception is GetCredentialCancellationException -> primaryException
            exception !is GetCredentialCancellationException -> exception
            else -> exception
        }

        val errorType = when (rootException) {
            is ApiException -> "ApiException(${rootException.statusCode})"
            is FirebaseAuthException -> rootException.errorCode
            is GetCredentialException -> rootException.type
            else -> rootException.javaClass.simpleName
        }
        val primaryRaw = primaryException?.message?.trim().orEmpty()
        val currentRaw = rootException.message?.trim()?.takeIf { it.isNotEmpty() }
            ?: rootException.localizedMessage?.trim()?.takeIf { it.isNotEmpty() }
            ?: exception.message?.trim().orEmpty()

        val combinedRaw = buildString {
            append(currentRaw.ifEmpty { rootException.javaClass.name })
            if (primaryRaw.isNotEmpty() && primaryRaw != currentRaw) {
                append(" | السبب الأولي: ").append(primaryRaw)
            }
            if (stageDiagnostics.isNotEmpty()) {
                append(" | المسار: ").append(stageDiagnostics.joinToString(" -> "))
            }
        }

        val statusCode = ERROR_CODE_REGEX.find(combinedRaw)?.value
        val codeLabel = if (statusCode != null && !errorType.contains(statusCode)) {
            "$statusCode / $errorType"
        } else {
            errorType
        }

        val runtimeSha1 = context?.let { getApkSigningSha1(it) }.orEmpty()
        val runtimeSha256 = context?.let { getApkSigningSha256(it) }.orEmpty()
        val shaHint = buildString {
            if (runtimeSha1.isNotBlank()) append(" [SHA-1 الفعلي للـ APK: $runtimeSha1]")
            if (runtimeSha256.isNotBlank()) append(" [SHA-256: $runtimeSha256]")
        }

        return when {
            combinedRaw.contains("12500") || statusCode == "12500:" -> {
                "فشل Google Sign-In بالرمز (12500 / SIGN_IN_FAILED): $combinedRaw — " +
                    "تأكد في Google Cloud Console لمشروع drama-plus66 (APIs & Services > OAuth consent screen) " +
                    "من حفظ اسم التطبيق وبريد الدعم ونشر شاشة موافقة OAuth (Publish App) أو إضافة بريدك ضمن Test users.$shaHint"
            }

            combinedRaw.contains("28444") ||
                combinedRaw.contains("Developer console is not set up correctly", ignoreCase = true) ||
                combinedRaw.contains("DEVELOPER_ERROR", ignoreCase = true) ||
                statusCode == "10:" ||
                (rootException is ApiException && rootException.statusCode == 10) -> {
                "فشل Google Sign-In بسبب إعدادات OAuth / شهادة التوقيع " +
                    "(الرمز: $codeLabel): $combinedRaw — " +
                    "1) تأكد من أن بصمة SHA-1 الفعلية للـ APK المثبت أدناه مسجلة في Firebase Console لتطبيق com.aistudio.dramaplus.rtxwkm. " +
                    "2) تأكد في Google Cloud Console (OAuth consent screen لمشروع drama-plus66) من نشر التطبيق (In production) أو إضافة بريدك في Test users.$shaHint"
            }

            combinedRaw.contains("[16]") ||
                combinedRaw.contains("Account reauth failed", ignoreCase = true) ||
                statusCode == "16:" -> {
                "فشل تفويض حساب Google بالرمز ($codeLabel): $combinedRaw — " +
                    "تحقق من نشر شاشة OAuth Consent Screen في Google Cloud Console لمشروع drama-plus66 وتطابق بصمة SHA-1 للـ APK.$shaHint"
            }

            rootException is NoCredentialException ||
                combinedRaw.contains("TYPE_NO_CREDENTIAL") ||
                combinedRaw.contains("28433") ||
                combinedRaw.contains("Cannot find a matching credential", ignoreCase = true) -> {
                "فشل استرجاع حساب Google بالرمز ($codeLabel): $combinedRaw — " +
                    "تأكد من تطابق بصمة SHA-1 للـ APK المثبت على الهاتف مع البصمة المسجلة في Firebase Console " +
                    "(في حال بناء الـ APK عبر GitHub Actions تأكد من استخدام نفس debug.keystore)، وتفعيل Google Play Services.$shaHint"
            }

            rootException is FirebaseAuthException -> {
                "فشل FirebaseAuth.signInWithCredential (الرمز: ${rootException.errorCode}): $combinedRaw$shaHint"
            }

            rootException is GetCredentialCancellationException ||
                (rootException is ApiException && rootException.statusCode == 12501) -> {
                "توقفت عملية Google Sign-In وأعادت خدمات Google Play الرمز " +
                    "(RESULT_CANCELED / $codeLabel بعد ${elapsedMs}ms): $combinedRaw$shaHint"
            }

            else -> {
                "فشل تسجيل الدخول عبر Google (الرمز: $codeLabel): $combinedRaw$shaHint"
            }
        }
    }

    /**
     * Reads the runtime SHA-1 signing certificate fingerprint of the currently installed APK.
     */
    fun getApkSigningSha1(context: Context): String = getApkSigningDigest(context, "SHA-1")

    /**
     * Reads the runtime SHA-256 signing certificate fingerprint of the currently installed APK.
     */
    fun getApkSigningSha256(context: Context): String = getApkSigningDigest(context, "SHA-256")

    @Suppress("DEPRECATION")
    private fun getApkSigningDigest(context: Context, algorithm: String): String {
        return try {
            val pm = context.packageManager
            val sigBytes: ByteArray? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val pkgInfo = pm.getPackageInfo(
                    context.packageName,
                    PackageManager.GET_SIGNING_CERTIFICATES
                )
                val signingInfo = pkgInfo.signingInfo
                val signatures = if (signingInfo != null) {
                    if (signingInfo.hasMultipleSigners()) {
                        signingInfo.apkContentsSigners
                    } else {
                        signingInfo.signingCertificateHistory
                    }
                } else null
                signatures?.firstOrNull()?.toByteArray()
            } else {
                val pkgInfo = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
                pkgInfo.signatures?.firstOrNull()?.toByteArray()
            }
            if (sigBytes == null) return ""
            val digest = MessageDigest.getInstance(algorithm).digest(sigBytes)
            digest.joinToString(":") { "%02X".format(it) }
        } catch (_: Throwable) {
            ""
        }
    }

    @Suppress("DEPRECATION")
    fun signOut(
        context: Context,
        scope: CoroutineScope,
        onComplete: () -> Unit
    ) {
        try {
            authOrNull?.signOut()
        } catch (_: Throwable) {
        }
        val signOutVerificationEpoch = synchronized(adminVerificationStateLock) {
            _simulatedActiveAuthUid = null
            lastKnownActiveAuthUid = null
            val epoch = verificationEpoch.incrementAndGet()
            removeFirestoreRoleListenersLocked()
            lastAdminSeriesCatalog = emptyList()
            cachedServerOwnerGuardDoc = null
            cachedServerOwnerGuardUid = null
            cachedServerManagedUserDoc = null
            cachedServerManagedUserUid = null
            cachedAdminVerificationEpoch = 0L
            cachedAdminVerification = AdminVerificationResult()
            epoch
        }
        hasCompletedLegacyDemoPurgeInSession = false
        val roboDelayMs = if (isRobolectricWithoutEmulatorEnv) simulatedSignOutCompletionDelayMsForTest else 0L
        val signOutContext = if (isRobolectricWithoutEmulatorEnv && roboDelayMs > 0L) {
            NonCancellable + kotlinx.coroutines.Dispatchers.Default
        } else {
            NonCancellable
        }
        scope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            withContext(signOutContext) {
                try {
                    if (isRobolectricWithoutEmulatorEnv) {
                        if (roboDelayMs > 0L) {
                            kotlinx.coroutines.delay(roboDelayMs)
                        }
                    } else {
                        val credentialManager = CredentialManager.create(context)
                        try {
                            credentialManager.clearCredentialState(ClearCredentialStateRequest())
                        } catch (e: Exception) {
                            Log.w(TAG, "Failed to clear credential state: ${e.message}")
                        }
                        try {
                            clearPlayServicesCredentialStateDirect(context)
                        } catch (_: Throwable) {
                        }
                        try {
                            GoogleSignIn.getClient(
                                context,
                                GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN).build()
                            ).signOut().await()
                        } catch (_: Throwable) {
                        }
                    }
                } finally {
                    val isSignOutStillActive = synchronized(adminVerificationStateLock) {
                        verificationEpoch.get() == signOutVerificationEpoch && resolveActiveAuthUid() == null
                    }
                    if (isSignOutStillActive) {
                        try {
                            authOrNull?.signOut()
                        } catch (_: Throwable) {
                        }
                        synchronized(adminVerificationStateLock) {
                            if (verificationEpoch.get() == signOutVerificationEpoch && resolveActiveAuthUid() == null) {
                                _simulatedActiveAuthUid = null
                                lastKnownActiveAuthUid = null
                                removeFirestoreRoleListenersLocked()
                                lastAdminSeriesCatalog = emptyList()
                                cachedServerOwnerGuardDoc = null
                                cachedServerOwnerGuardUid = null
                                cachedServerManagedUserDoc = null
                                cachedServerManagedUserUid = null
                                cachedAdminVerificationEpoch = 0L
                                cachedAdminVerification = AdminVerificationResult()
                            }
                        }
                        hasCompletedLegacyDemoPurgeInSession = false
                    }
                    onComplete()
                }
            }
        }
    }

    /**
     * Purges the legacy demo Firestore documents (`/series/series_crimson_shadow`, all episodes under
     * `/series/series_crimson_shadow/episodes`, and any coupled `/series_rights/series_crimson_shadow`)
     * with strict pre-flight validation and sequential `Result` verification:
     * 1. Requires the authenticated caller to be the verified **Primary Owner** (`requireVerifiedPrimaryOwnerUid()`),
     *    because reading and deleting `/series_rights/series_crimson_shadow` requires `isCallerPrimaryOwner()`.
     *    Sub-Admins are rejected upfront before any unpublish or episode deletion step so they never leave
     *    behind a partially modified draft series.
     * 2. Inspects the parent series document AND all episodes in `/series/series_crimson_shadow/episodes`.
     * 3. Detects incompatible legacy states before performing any write:
     *    - Orphaned episodes under `/series/series_crimson_shadow/episodes` with no parent `/series/series_crimson_shadow`
     *      document (documented Firestore rules limitation: episode delete requires `exists(parentSeriesPath)`).
     *      Never creates a fake parent series document.
     *    - Legacy `/series/series_crimson_shadow` missing required modern schema fields (`REQUIRED_SERIES_KEYS`)
     *      or valid types.
     *    - Counter mismatch between stored parent counters (`totalEpisodesCount`, `publishedEpisodesCount`,
     *      `publishedToAudienceEpisodesCount`) and actual episode documents in `/episodes`. Never fabricates or
     *      spoofs counters to bypass rules.
     * 4. Executes sequential steps checking every `Result` and aborting immediately on failure:
     *    - `adminUnpublishSeriesInFirestore` (if published/publishing/unpublishing)
     *    - `adminDeleteEpisodeInFirestore` for every episode under `/series/series_crimson_shadow/episodes`
     *      (which also deletes any dependent comments and `/episode_stats/{episodeId}` first)
     *    - `adminDeleteSeriesInFirestore(seriesId = LEGACY_DEMO_SERIES_ID, deleteSeriesRightsIfPresent = true)`
     */
    suspend fun purgeLegacyDemoDocumentsWithResult(): Result<Boolean> {
        val ownerCheck = requireVerifiedPrimaryOwnerUid()
        if (ownerCheck.isFailure) {
            val err = ownerCheck.exceptionOrNull()
                ?: SecurityException("تنظيف مستندات Legacy يتطلب صلاحية المالك الأساسي (Primary Owner)")
            Log.w(TAG, "Skipping legacy demo purge: caller is not verified Primary Owner (${err.message})")
            return Result.failure(err)
        }
        val db = firestoreOrNull
            ?: return Result.failure(IllegalStateException("Cloud Firestore غير مهيأ لتنظيف بيانات Legacy"))

        return try {
            val seriesRef = db.collection("series").document(LEGACY_DEMO_SERIES_ID)
            val rightsRef = db.collection("series_rights").document(LEGACY_DEMO_SERIES_ID)

            val initialSeriesSnap = seriesRef.get().await()
            val allEpSnap = seriesRef.collection("episodes").get().await()
            val allEpDocs = allEpSnap.documents

            val seriesExists = initialSeriesSnap.exists()
            val wasLegacySeries = isLegacyDemoSeriesDoc(initialSeriesSnap)
            val hasAnyLegacyEpisode = allEpDocs.any { isLegacyDemoEpisodeDoc(it) }

            // Case 1: Orphaned episode(s) under /series/series_crimson_shadow/episodes without parent series doc.
            // Firestore rules require exists(parentSeriesPath) on episode delete; we must NEVER create a fake parent series.
            if (!seriesExists && allEpDocs.isNotEmpty()) {
                val msg = "تعذر تنظيف بيانات Legacy: توجد حلقات يتيمة (${allEpDocs.size}) تحت المسار " +
                    "/series/$LEGACY_DEMO_SERIES_ID/episodes بدون مستند مسلسل أب، ولا تسمح قواعد Firestore الحالية " +
                    "بحذفها دون تعديل القواعد أو معالجة إدارية منفصلة"
                Log.w(TAG, msg)
                return Result.failure(IllegalStateException(msg))
            }

            // If neither the legacy series nor any legacy episode exists, check if there is an orphaned rights doc
            if (!wasLegacySeries && !hasAnyLegacyEpisode) {
                hasCompletedLegacyDemoPurgeInSession = true
                return Result.success(true)
            }

            if (!seriesExists) {
                hasCompletedLegacyDemoPurgeInSession = true
                return Result.success(true)
            }

            // Case 2: Verify modern schema fields on /series/series_crimson_shadow before any mutation.
            val seriesData = initialSeriesSnap.data.orEmpty()
            val missingKeys = REQUIRED_SERIES_KEYS - seriesData.keys
            val unexpectedKeys = seriesData.keys - ALLOWED_SERIES_KEYS
            val status = (seriesData["publicationStatus"] as? String)?.trim().orEmpty()
            val category = (seriesData["category"] as? String)?.trim().orEmpty()
            val storedTotal = readIntegralLongExact(seriesData["totalEpisodesCount"])
            val storedPub = readIntegralLongExact(seriesData["publishedEpisodesCount"])
            val storedAud = readIntegralLongExact(seriesData["publishedToAudienceEpisodesCount"])
            val lastBatchIdx = readIntegralLongExact(seriesData["lastPublishedBatchIndex"])
            val totalBatches = readIntegralLongExact(seriesData["totalPublishBatches"])
            val updatedAt = readIntegralLongExact(seriesData["updatedAtEpochMs"])
            val rightsExpireAt = readIntegralLongExact(seriesData["rightsExpireAtEpochMs"])

            val hasValidModernSeriesSchema = missingKeys.isEmpty() &&
                unexpectedKeys.isEmpty() &&
                (seriesData["seriesId"] as? String)?.trim() == LEGACY_DEMO_SERIES_ID &&
                (seriesData["title"] as? String)?.trim()?.isNotEmpty() == true &&
                (seriesData["description"] as? String)?.trim()?.isNotEmpty() == true &&
                category in ALLOWED_SERIES_CATEGORIES &&
                seriesData["isFeatured"] is Boolean &&
                seriesData["isExclusive"] is Boolean &&
                seriesData["isPublished"] is Boolean &&
                seriesData["publicCatalogEligible"] is Boolean &&
                status in ALLOWED_PUBLICATION_STATUSES &&
                storedTotal != null && storedTotal >= 0L &&
                storedPub != null && storedPub >= 0L &&
                storedAud != null && storedAud >= 0L &&
                lastBatchIdx != null && lastBatchIdx >= 0L &&
                totalBatches != null && totalBatches >= 0L &&
                updatedAt != null && updatedAt > 0L &&
                rightsExpireAt != null && rightsExpireAt >= 0L &&
                (seriesData["updatedByUid"] as? String)?.trim()?.isNotEmpty() == true

            val allEpisodesHaveRequiredBooleanFlags = allEpDocs.all { epDoc ->
                val epData = epDoc.data.orEmpty()
                REQUIRED_EPISODE_KEYS.all { it in epData } &&
                    epData["isPublished"] is Boolean &&
                    epData["seriesIsPublished"] is Boolean
            }

            if (!hasValidModernSeriesSchema || !allEpisodesHaveRequiredBooleanFlags) {
                val msg = "تعذر تنظيف بيانات Legacy: مستند المسلسل ($LEGACY_DEMO_SERIES_ID) يفتقد حقول المخطط الحديث " +
                    "(missingKeys=$missingKeys, unexpectedKeys=$unexpectedKeys, validEpisodeFlags=$allEpisodesHaveRequiredBooleanFlags) " +
                    "ويتطلب ترحيلاً آمناً أو معالجة إدارية منفصلة دون تعديل غير آمن"
                Log.w(TAG, msg)
                return Result.failure(IllegalStateException(msg))
            }

            // Case 3: Verify exact counter integrity against actual episode documents in /episodes before any mutation.
            val actualTotalCount = allEpDocs.size.toLong()
            val actualPublishedCount = allEpDocs.count { it.getBoolean("isPublished") == true }.toLong()
            val actualAudienceCount = allEpDocs.count { it.getBoolean("seriesIsPublished") == true }.toLong()

            val countersMatchActualEpisodes = storedTotal == actualTotalCount &&
                storedPub == actualPublishedCount &&
                storedAud == actualAudienceCount &&
                (status != "published" || actualAudienceCount == actualPublishedCount) &&
                (status != "draft" || actualAudienceCount == 0L)

            if (!countersMatchActualEpisodes) {
                val msg = "تعذر تنظيف بيانات Legacy: عدم تطابق عدادات المسلسل ($LEGACY_DEMO_SERIES_ID) مع الحلقات الفعلية " +
                    "(storedTotal=$storedTotal/actual=$actualTotalCount, storedPublished=$storedPub/actual=$actualPublishedCount, " +
                    "storedAudience=$storedAud/actual=$actualAudienceCount, status=$status) — يمنع تزوير العدادات ويتطلب معالجة إدارية منفصلة"
                Log.w(TAG, msg)
                return Result.failure(IllegalStateException(msg))
            }

            // Step 1: Unpublish if currently published, publishing, or unpublishing
            val isSeriesPublishedFlag = seriesData["isPublished"] == true
            if (status in setOf("published", "publishing", "unpublishing") || isSeriesPublishedFlag || (storedAud ?: 0L) > 0L) {
                val unpubResult = adminUnpublishSeriesInFirestore(LEGACY_DEMO_SERIES_ID)
                if (unpubResult.isFailure) {
                    val err = unpubResult.exceptionOrNull()
                    val msg = "فشل سحب نشر مسلسل Legacy ($LEGACY_DEMO_SERIES_ID) أثناء التنظيف: ${err?.message}"
                    Log.w(TAG, msg)
                    return Result.failure(IllegalStateException(msg, err))
                }
            }

            // Step 2: Delete ALL episodes under /series/series_crimson_shadow/episodes sequentially, checking Result on each
            val sortedEpisodesToDelete = allEpDocs.sortedWith(
                compareByDescending<com.google.firebase.firestore.DocumentSnapshot> {
                    it.getLong("episodeNumber") ?: 0L
                }.thenBy { it.id }
            )
            for (epDoc in sortedEpisodesToDelete) {
                val epId = epDoc.id.trim()
                if (epId.isEmpty()) continue
                val delEpResult = adminDeleteEpisodeInFirestore(LEGACY_DEMO_SERIES_ID, epId)
                if (delEpResult.isFailure) {
                    val err = delEpResult.exceptionOrNull()
                    val msg = "فشل حذف الحلقة ($epId) أثناء تنظيف مسلسل Legacy ($LEGACY_DEMO_SERIES_ID): ${err?.message}"
                    Log.w(TAG, msg)
                    return Result.failure(IllegalStateException(msg, err))
                }
            }

            // Step 3: Confirm all episodes are deleted, then delete parent series and coupled /series_rights
            val remainingEps = seriesRef.collection("episodes").limit(1).get().await()
            if (!remainingEps.isEmpty) {
                val msg = "تعذر حذف مسلسل Legacy ($LEGACY_DEMO_SERIES_ID): لا تزال هناك حلقات متبقية تحت المسلسل"
                Log.w(TAG, msg)
                return Result.failure(IllegalStateException(msg))
            }

            val delSeriesResult = adminDeleteSeriesInFirestore(
                seriesId = LEGACY_DEMO_SERIES_ID,
                deleteSeriesRightsIfPresent = true
            )
            if (delSeriesResult.isFailure) {
                val err = delSeriesResult.exceptionOrNull()
                val msg = "فشل حذف مسلسل Legacy ($LEGACY_DEMO_SERIES_ID) أو وثيقة الحقوق المرتبطة به: ${err?.message}"
                Log.w(TAG, msg)
                return Result.failure(IllegalStateException(msg, err))
            }

            val finalSeriesSnap = seriesRef.get().await()
            val finalRightsSnap = runCatching { rightsRef.get().await() }.getOrNull()
            val finalRemainingEps = seriesRef.collection("episodes").limit(1).get().await()
            val completelyPurged = !finalSeriesSnap.exists() &&
                (finalRightsSnap == null || !finalRightsSnap.exists()) &&
                finalRemainingEps.isEmpty

            if (completelyPurged) {
                hasCompletedLegacyDemoPurgeInSession = true
                Result.success(true)
            } else {
                val msg = "لم يكتمل حذف جميع مستندات Legacy ($LEGACY_DEMO_SERIES_ID) من السحابة"
                Log.w(TAG, msg)
                Result.failure(IllegalStateException(msg))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Legacy demo purge failed with exception: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun purgeLegacyDemoDocumentsIfAdmin(): Boolean {
        return purgeLegacyDemoDocumentsWithResult().getOrDefault(false)
    }

    private fun isLegacyDemoSeriesDoc(doc: com.google.firebase.firestore.DocumentSnapshot?): Boolean {
        if (doc == null || !doc.exists()) return false
        return doc.id.trim() == LEGACY_DEMO_SERIES_ID &&
            doc.getLong("updatedAtEpochMs") == LEGACY_DEMO_SERIES_TIMESTAMP_MS
    }

    private fun isLegacyDemoEpisodeDoc(doc: com.google.firebase.firestore.DocumentSnapshot): Boolean {
        val epId = (doc.getString("episodeId")?.trim()?.takeIf { it.isNotEmpty() } ?: doc.id).trim()
        return epId == LEGACY_DEMO_FIRESTORE_EPISODE_ID
    }

    /**
     * Fetches the complete Series & Episodes catalog from Cloud Firestore with structured outcome:
     * 1. Reads all `/series/{seriesId}` documents.
     * 2. Attempts `collectionGroup("episodes")` first. When `collectionGroup("episodes")` succeeds,
     *    groups episodes by `seriesId` in memory (`groupBy`) and executes ZERO per-series `/series/{seriesId}/episodes`
     *    subcollection queries (eliminating N+1 queries).
     * 3. Uses bounded per-series `/series/{seriesId}/episodes` fallback ONLY when `collectionGroup("episodes")`
     *    fails (e.g. `PERMISSION_DENIED` under rules without a wildcard collectionGroup match).
     * 4. Restores all series metadata (`releaseYear`, `viewsCount`, `viewsCountLabel`, `isFeatured`, `isExclusive`,
     *    `category`, `secondaryCategory`, `rating`, `tagline`, `director`, `ageRating`, `cast`, `publishedAtEpochMs`)
     *    without injecting misleading defaults when fields are absent.
     */
    @Volatile
    var simulatedSyncResultOverride: CatalogSyncResult? = null

    @Volatile
    private var calibratedServerEpochMsAtAnchor: Long = 0L

    @Volatile
    private var calibratedMonotonicElapsedMsAtAnchor: Long = 0L

    @Volatile
    private var calibratedHalfRttMarginMs: Long = 0L

    private fun readMonotonicElapsedRealtimeMs(): Long {
        return try {
            val elapsed = android.os.SystemClock.elapsedRealtime()
            if (elapsed > 0L) elapsed else System.nanoTime() / 1_000_000L
        } catch (_: Throwable) {
            System.nanoTime() / 1_000_000L
        }
    }

    /**
     * Calibrates the client's monotonic clock (`SystemClock.elapsedRealtime()`) against authoritative
     * server time without ever treating a cached Firebase ID Token's `issuedAtTimestamp` as current time:
     * 1. Measures `mStart = readMonotonicElapsedRealtimeMs()` immediately before a live network round-trip.
     * 2. Requests a live HTTP `Date` header from Google (`https://www.googleapis.com/generate_204`)
     *    or, if unavailable and a user is signed in, performs a forced live token refresh (`getIdToken(true)`).
     * 3. Measures `mEnd = readMonotonicElapsedRealtimeMs()` immediately after response arrival.
     * 4. Rejects any round-trip whose RTT exceeds [MAX_CALIBRATION_RTT_MS] (60s).
     * 5. Stores `T_anchor = T_server_raw + 1000ms (1s ceiling quantization) + ceil(RTT / 2)`
     *    bound to `M_anchor = mEnd`.
     */
    suspend fun calibrateServerClockLive(): Boolean = withContext(kotlinx.coroutines.Dispatchers.IO) {
        // Attempt 1: Live HTTP HEAD Date header from Google endpoint
        try {
            val mStart = readMonotonicElapsedRealtimeMs()
            val conn = (java.net.URL(GOOGLE_TIME_CALIBRATION_URL).openConnection() as java.net.HttpURLConnection).apply {
                requestMethod = "HEAD"
                instanceFollowRedirects = false
                useCaches = false
                connectTimeout = 2_500
                readTimeout = 2_500
            }
            val serverDateMs = try {
                conn.connect()
                conn.date
            } finally {
                conn.disconnect()
            }
            val mEnd = readMonotonicElapsedRealtimeMs()
            val rttMs = (mEnd - mStart).coerceAtLeast(0L)
            if (serverDateMs > 1_700_000_000_000L && rttMs <= MAX_CALIBRATION_RTT_MS) {
                val halfRtt = (rttMs + 1L) / 2L
                calibratedServerEpochMsAtAnchor = serverDateMs + 1_000L + halfRtt
                calibratedMonotonicElapsedMsAtAnchor = mEnd
                calibratedHalfRttMarginMs = halfRtt
                return@withContext true
            }
        } catch (_: Throwable) {
            // Fall through to Attempt 2
        }

        // Attempt 2: Forced live Firebase Auth token refresh (getIdToken(true) ONLY — NEVER getIdToken(false))
        val currentUser = authOrNull?.currentUser
        if (currentUser != null) {
            try {
                val mStart = readMonotonicElapsedRealtimeMs()
                val tokenResult = currentUser.getIdToken(true).await()
                val mEnd = readMonotonicElapsedRealtimeMs()
                val rttMs = (mEnd - mStart).coerceAtLeast(0L)
                val iatSeconds = tokenResult.issuedAtTimestamp
                if (iatSeconds > 1_700_000_000L && rttMs <= MAX_CALIBRATION_RTT_MS) {
                    val halfRtt = (rttMs + 1L) / 2L
                    calibratedServerEpochMsAtAnchor = (iatSeconds * 1_000L) + 1_000L + halfRtt
                    calibratedMonotonicElapsedMsAtAnchor = mEnd
                    calibratedHalfRttMarginMs = halfRtt
                    return@withContext true
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Ignore and fall back
            }
        }
        false
    }

    /**
     * Computes the server-aligned query threshold timestamp `T_query` in milliseconds for
     * `.whereGreaterThan("rightsExpireAtEpochMs", T_query)` so that Firestore Security Rules can
     * statically prove `resource.data.rightsExpireAtEpochMs > request.time.toMillis()` even when
     * the device wall clock (`System.currentTimeMillis()`) is skewed behind or ahead of the server:
     *
     * `T_est(M_now) = T_anchor + (M_now - M_anchor)`
     * `T_query = T_est(M_now) + ceil(RTT / 2) + SERVER_QUERY_SAFETY_BUFFER_MS (60_000ms)`
     */
    suspend fun resolveEstimatedServerNowMs(): Long {
        simulatedServerNowEpochMsOverride?.let { return it }
        val mNowInitial = readMonotonicElapsedRealtimeMs()
        val hasFreshAnchor = calibratedServerEpochMsAtAnchor > 0L &&
            mNowInitial >= calibratedMonotonicElapsedMsAtAnchor &&
            (mNowInitial - calibratedMonotonicElapsedMsAtAnchor) <= CALIBRATION_TTL_MS

        if (!hasFreshAnchor) {
            calibrateServerClockLive()
        }

        val anchorServerMs = calibratedServerEpochMsAtAnchor
        val anchorMonotonicMs = calibratedMonotonicElapsedMsAtAnchor
        val mNow = readMonotonicElapsedRealtimeMs()

        return if (anchorServerMs > 0L && mNow >= anchorMonotonicMs && (mNow - anchorMonotonicMs) <= CALIBRATION_TTL_MS) {
            val elapsedSinceAnchorMs = mNow - anchorMonotonicMs
            anchorServerMs + elapsedSinceAnchorMs
        } else {
            System.currentTimeMillis()
        }
    }

    suspend fun resolveServerAlignedQueryTimestampMs(): Long {
        val estimatedServerNowMs = resolveEstimatedServerNowMs()
        val anchorServerMs = calibratedServerEpochMsAtAnchor
        val anchorMonotonicMs = calibratedMonotonicElapsedMsAtAnchor
        val halfRttMs = calibratedHalfRttMarginMs
        val mNow = readMonotonicElapsedRealtimeMs()

        return if (anchorServerMs > 0L && mNow >= anchorMonotonicMs && (mNow - anchorMonotonicMs) <= CALIBRATION_TTL_MS) {
            estimatedServerNowMs + halfRttMs + SERVER_QUERY_SAFETY_BUFFER_MS
        } else {
            estimatedServerNowMs + SERVER_QUERY_SAFETY_BUFFER_MS
        }
    }

    private fun readLongField(fields: Map<String, Any?>, key: String, defaultVal: Long = 0L): Long {
        return when (val raw = fields[key]) {
            is Long -> raw
            is Int -> raw.toLong()
            is Double -> raw.toLong()
            is Float -> raw.toLong()
            is Number -> raw.toLong()
            else -> defaultVal
        }
    }

    private fun readDoubleField(fields: Map<String, Any?>, key: String): Double? {
        return when (val raw = fields[key]) {
            is Double -> raw
            is Float -> raw.toDouble()
            is Number -> raw.toDouble()
            else -> null
        }
    }

    private fun isLegacyDemoSeriesMap(id: String, fields: Map<String, Any?>?): Boolean {
        if (fields == null) return false
        return id.trim() == LEGACY_DEMO_SERIES_ID &&
            readLongField(fields, "updatedAtEpochMs", -1L) == LEGACY_DEMO_SERIES_TIMESTAMP_MS
    }

    private fun isLegacyDemoEpisodeMap(id: String, fields: Map<String, Any?>?): Boolean {
        val cleanId = id.trim()
        val fieldEpId = (fields?.get("episodeId") as? String)?.trim().orEmpty()
        return cleanId == LEGACY_DEMO_FIRESTORE_EPISODE_ID || fieldEpId == LEGACY_DEMO_FIRESTORE_EPISODE_ID
    }

    /**
     * Evaluates whether a raw series field map satisfies all 5 mandatory Public Catalog conditions:
     * 1. Present in the authorized `Q1` result set (`seriesId in authorizedQ1SeriesIds`)
     * 2. `isPublished == true`
     * 3. `publicCatalogEligible == true`
     * 4. `publicationStatus == "published"`
     * 5. `rightsExpireAtEpochMs > estimatedServerNowMs` (missing/null resolves to `0L`, never perpetual)
     */
    fun isSeriesMapEligibleForPublicCatalog(
        seriesId: String,
        fields: Map<String, Any?>?,
        authorizedQ1SeriesIds: Set<String>,
        estimatedServerNowMs: Long
    ): Boolean {
        val cleanId = seriesId.trim()
        if (cleanId.isEmpty() || isLegacyDemoSeriesMap(cleanId, fields)) return false
        if (cleanId !in authorizedQ1SeriesIds) return false
        if (fields == null) return false

        val isPublished = fields["isPublished"] as? Boolean ?: false
        val publicCatalogEligible = fields["publicCatalogEligible"] as? Boolean ?: false
        val publicationStatus = (fields["publicationStatus"] as? String)?.trim().orEmpty()
        val rightsExpireAtEpochMs = readLongField(fields, "rightsExpireAtEpochMs", 0L)

        return isPublished &&
            publicCatalogEligible &&
            publicationStatus == "published" &&
            rightsExpireAtEpochMs > estimatedServerNowMs
    }

    /**
     * Post-merge final gate enforcing that every [ShortSeries] in the public viewer catalog satisfies:
     * - Membership in the authorized `Q1` Firestore result set (`authorizedQ1FieldsById`)
     * - `isPublished == true` (verified on Q1 Firestore document)
     * - `publicCatalogEligible == true` (verified on both ShortSeries and Q1 Firestore document)
     * - `publicationStatus == "published"` (verified on Q1 Firestore document)
     * - `rightsExpireAtEpochMs > estimatedServerNowMs` (verified on both ShortSeries and Q1 Firestore document)
     */
    fun filterPublicCatalogEligibleSeries(
        candidates: List<ShortSeries>,
        authorizedQ1FieldsById: Map<String, Map<String, Any?>?>,
        estimatedServerNowMs: Long
    ): List<ShortSeries> {
        if (candidates.isEmpty() || authorizedQ1FieldsById.isEmpty()) return emptyList()
        val authorizedIds = authorizedQ1FieldsById.keys
        return candidates.filter { series ->
            val cleanId = series.id.trim()
            val q1Fields = authorizedQ1FieldsById[cleanId]
            series.publicCatalogEligible &&
                series.rightsExpireAtEpochMs > estimatedServerNowMs &&
                isSeriesMapEligibleForPublicCatalog(
                    seriesId = cleanId,
                    fields = q1Fields,
                    authorizedQ1SeriesIds = authorizedIds,
                    estimatedServerNowMs = estimatedServerNowMs
                )
        }
    }

    private fun isEpisodeRecordEligibleForPublicCatalog(
        epRecord: RawFirestoreEpisodeRecord,
        expectedSeriesId: String
    ): Boolean {
        if (isLegacyDemoEpisodeMap(epRecord.id, epRecord.fields)) return false
        val docSeriesId = (epRecord.fields["seriesId"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
            ?: epRecord.seriesId.trim()
        if (docSeriesId != expectedSeriesId) return false
        val isPublished = epRecord.fields["isPublished"] as? Boolean ?: false
        val seriesIsPublished = epRecord.fields["seriesIsPublished"] as? Boolean ?: false
        return isPublished && seriesIsPublished
    }

    data class ParsedEpisodeLockMetadata(
        val isLockedByDefault: Boolean,
        val unlockCostCoins: Int,
        val hasValidLockMetadata: Boolean,
        val status: EpisodeLockMetadataStatus
    )

    /**
     * Phase 2L-2A — Strictly parses and validates `isLockedByDefault` and `unlockCostCoins` from a Firestore
     * `/series/{seriesId}/episodes/{episodeId}` field map (Fail-Closed policy):
     * - Requires `fields["isLockedByDefault"]` to be present and a strict `Boolean`.
     *   Missing or non-boolean `isLockedByDefault` ALWAYS returns `INVALID_OR_MISSING_LOCK_METADATA`
     *   (`hasValidLockMetadata = false`, fail-closed) and never becomes a free episode via constructor default.
     * - For an explicitly free episode (`isLockedByDefault == false`):
     *   - Accepts `unlockCostCoins == 0` (exact integer `0L`) or an absent `unlockCostCoins` field
     *     (consistent with `unlockEpisodeHandler` in `functions/src/index.ts`, which treats `isLockedByDefault === false`
     *     as free before reading `unlockCostCoins`), resolving to `EXPLICIT_UNLOCKED`.
     *   - Rejects any non-integer `unlockCostCoins` or any non-zero `unlockCostCoins` (`!= 0L`) on an unlocked
     *     episode as contradictory (`INVALID_OR_MISSING_LOCK_METADATA`).
     * - For an explicitly locked episode (`isLockedByDefault == true`):
     *   - Requires `unlockCostCoins` to be a strict integer in `1L..10_000L`, resolving to `EXPLICIT_LOCKED`.
     *   - Missing, `null`, non-integer, `<= 0` (including `0`), or `> 10_000` resolves to `INVALID_OR_MISSING_LOCK_METADATA`.
     */
    fun parseEpisodeLockMetadataFromFirestoreFields(
        fields: Map<String, Any?>?
    ): ParsedEpisodeLockMetadata {
        if (fields == null || !fields.containsKey("isLockedByDefault")) {
            return ParsedEpisodeLockMetadata(
                isLockedByDefault = true,
                unlockCostCoins = 0,
                hasValidLockMetadata = false,
                status = EpisodeLockMetadataStatus.INVALID_OR_MISSING_LOCK_METADATA
            )
        }
        val rawLocked = fields["isLockedByDefault"]
        if (rawLocked !is Boolean) {
            return ParsedEpisodeLockMetadata(
                isLockedByDefault = true,
                unlockCostCoins = 0,
                hasValidLockMetadata = false,
                status = EpisodeLockMetadataStatus.INVALID_OR_MISSING_LOCK_METADATA
            )
        }

        val hasCostKey = fields.containsKey("unlockCostCoins")
        val rawCostVal = fields["unlockCostCoins"]
        val parsedCostLong: Long? = if (hasCostKey && rawCostVal != null) {
            readIntegralLongExact(rawCostVal)
        } else {
            null
        }

        return if (!rawLocked) {
            // Explicitly free episode:
            // If `unlockCostCoins` key is present, it must not be explicitly null, non-integer, or non-zero.
            if (hasCostKey && (rawCostVal == null || parsedCostLong == null || parsedCostLong != 0L)) {
                ParsedEpisodeLockMetadata(
                    isLockedByDefault = true,
                    unlockCostCoins = 0,
                    hasValidLockMetadata = false,
                    status = EpisodeLockMetadataStatus.INVALID_OR_MISSING_LOCK_METADATA
                )
            } else {
                ParsedEpisodeLockMetadata(
                    isLockedByDefault = false,
                    unlockCostCoins = 0,
                    hasValidLockMetadata = true,
                    status = EpisodeLockMetadataStatus.EXPLICIT_UNLOCKED
                )
            }
        } else {
            // Explicitly locked episode: require integer cost in 1..10_000
            if (!hasCostKey || rawCostVal == null || parsedCostLong == null || parsedCostLong !in 1L..MAX_EPISODE_UNLOCK_POINTS_COST) {
                ParsedEpisodeLockMetadata(
                    isLockedByDefault = true,
                    unlockCostCoins = 0,
                    hasValidLockMetadata = false,
                    status = EpisodeLockMetadataStatus.INVALID_OR_MISSING_LOCK_METADATA
                )
            } else {
                ParsedEpisodeLockMetadata(
                    isLockedByDefault = true,
                    unlockCostCoins = parsedCostLong.toInt(),
                    hasValidLockMetadata = true,
                    status = EpisodeLockMetadataStatus.EXPLICIT_LOCKED
                )
            }
        }
    }

    /**
     * Public/testable alias for [buildShortSeriesFromRawRecord] mapping a Firestore series record and its
     * episode records into a [ShortSeries] with strict episode lock metadata validation.
     */
    fun buildRemoteSeriesFromFirestoreRecord(
        seriesId: String,
        seriesFields: Map<String, Any?>,
        allRemoteEpRecords: List<RawFirestoreEpisodeRecord>,
        baseSeries: ShortSeries? = null,
        requirePublishedEpisodesOnly: Boolean = true
    ): ShortSeries = buildShortSeriesFromRawRecord(
        seriesId = seriesId,
        seriesFields = seriesFields,
        allRemoteEpRecords = allRemoteEpRecords,
        baseSeries = baseSeries,
        requirePublishedEpisodesOnly = requirePublishedEpisodesOnly
    )

    private fun buildShortSeriesFromRawRecord(
        seriesId: String,
        seriesFields: Map<String, Any?>,
        allRemoteEpRecords: List<RawFirestoreEpisodeRecord>,
        baseSeries: ShortSeries?,
        requirePublishedEpisodesOnly: Boolean
    ): ShortSeries {
        val defaultSubtitles = emptyList<SubtitleCue>()
        val baseEpisodes = baseSeries?.episodes.orEmpty()
        val baseEpById = baseEpisodes.associateBy { it.id.trim() }
        val baseEpByNum = baseEpisodes.associateBy { it.episodeNumber }

        data class ParsedRemoteEpisode(
            val episode: Episode,
            val updatedAtEpochMs: Long
        )

        val eligibleEpRecords = if (requirePublishedEpisodesOnly) {
            allRemoteEpRecords.filter { isEpisodeRecordEligibleForPublicCatalog(it, seriesId) }
        } else {
            allRemoteEpRecords.filterNot { isLegacyDemoEpisodeMap(it.id, it.fields) }
        }

        val parsedRemoteEpisodes = eligibleEpRecords.mapNotNull { epRec ->
            val fields = epRec.fields
            val epId = ((fields["episodeId"] as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: epRec.id).trim()
            if (epId.isEmpty() || epId == LEGACY_DEMO_FIRESTORE_EPISODE_ID) return@mapNotNull null
            val existingById = baseEpById[epId]
            val rawNum = readLongField(fields, "episodeNumber", -1L).toInt()
            val epNumber = (if (rawNum > 0) rawNum else (existingById?.episodeNumber ?: 1)).coerceAtLeast(1)
            val existingEp = existingById ?: baseEpByNum[epNumber]
            val epTitle = (fields["title"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
                ?: existingEp?.title
                ?: "الحلقة $epNumber"
            val epSynopsis = (fields["synopsis"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
                ?: existingEp?.synopsis
                ?: epTitle
            val epDuration = (fields["durationLabel"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
                ?: existingEp?.durationLabel
                ?: "03:30"
            val rawDurationSec = readIntegralLongExact(fields["durationSeconds"])?.toInt()
            val resolvedDurationSeconds = if (rawDurationSec != null && rawDurationSec in 1..14_400) {
                rawDurationSec
            } else {
                existingEp?.durationSeconds ?: 20
            }
            val remoteUrl = (fields["videoUrl"] as? String)?.trim()?.takeIf {
                it.startsWith("https://") || it.startsWith("http://")
            } ?: existingEp?.effectiveVideoUrl
            val updatedAt = readLongField(fields, "updatedAtEpochMs", 0L)
            val parsedLockMetadata = parseEpisodeLockMetadataFromFirestoreFields(fields)

            val resolvedVerifiedLikesCount = synchronized(inMemoryFirestoreLock) {
                readIntegralLongExact(inMemoryEpisodeStatsDocs[epId]?.get("likesCount"))?.toInt()?.coerceAtLeast(0)
            } ?: existingEp?.likesBaseCount?.takeIf { it != 1240 && it >= 0 } ?: 0

            ParsedRemoteEpisode(
                episode = Episode(
                    id = epId,
                    seriesId = seriesId,
                    episodeNumber = epNumber,
                    title = epTitle,
                    synopsis = epSynopsis,
                    durationLabel = epDuration,
                    durationSeconds = resolvedDurationSeconds,
                    localVideoResId = existingEp?.localVideoResId ?: 0,
                    videoUrl = remoteUrl,
                    viewsLabel = existingEp?.viewsLabel ?: "جديد",
                    likesBaseCount = resolvedVerifiedLikesCount,
                    sharesBaseCount = existingEp?.sharesBaseCount ?: 310,
                    remoteVideoUrl = remoteUrl,
                    subtitles = existingEp?.subtitles ?: defaultSubtitles,
                    isLockedByDefault = parsedLockMetadata.isLockedByDefault,
                    unlockCostCoins = parsedLockMetadata.unlockCostCoins,
                    hasValidLockMetadata = parsedLockMetadata.hasValidLockMetadata
                ),
                updatedAtEpochMs = updatedAt
            )
        }

        // Deduplicate remote episodes by episodeNumber (keeping newest updatedAtEpochMs if duplicate docs exist)
        val deduplicatedRemoteByNumber = parsedRemoteEpisodes
            .groupBy { it.episode.episodeNumber }
            .mapValues { (_, list) ->
                list.maxByOrNull { it.updatedAtEpochMs }!!.episode
            }

        val finalEpisodesMapByNumber = LinkedHashMap<Int, Episode>()
        if (!requirePublishedEpisodesOnly) {
            for (baseEp in baseEpisodes) {
                finalEpisodesMapByNumber[baseEp.episodeNumber] = baseEp
            }
        }
        for ((epNum, remoteEp) in deduplicatedRemoteByNumber) {
            val staleEntryKey = finalEpisodesMapByNumber.entries
                .find { it.value.id == remoteEp.id && it.key != epNum }
                ?.key
            if (staleEntryKey != null) {
                finalEpisodesMapByNumber.remove(staleEntryKey)
            }
            finalEpisodesMapByNumber[epNum] = remoteEp
        }
        val mergedEpisodes = finalEpisodesMapByNumber.values.sortedBy { it.episodeNumber }

        val categoryStr = (seriesFields["category"] as? String)?.trim()
        val resolvedCategory = DramaCategory.entries.find {
            it.firestoreKey.equals(categoryStr, ignoreCase = true)
        } ?: baseSeries?.category ?: DramaCategory.DRAMA

        val coverKey = (seriesFields["coverKey"] as? String)?.trim()
        val decodedCoverMeta = decodeSeriesCoverMetadata(coverKey)
        val resolvedCoverResId = if (!coverKey.isNullOrBlank()) {
            resolveCoverResIdFromKey(decodedCoverMeta.coverToken, seriesId)
        } else {
            baseSeries?.coverResId ?: resolveCoverResIdFromKey(null, seriesId)
        }
        val resolvedCoverImageUrl = if ("coverImageUrl" in seriesFields) {
            (seriesFields["coverImageUrl"] as? String)?.trim()?.takeIf { isValidHttpsUrl(it) }.orEmpty()
        } else {
            baseSeries?.coverImageUrl?.trim()?.takeIf { isValidHttpsUrl(it) }.orEmpty()
        }

        val secondaryCatStr = (seriesFields["secondaryCategory"] as? String)?.trim()
        val resolvedSecondaryCategory = DramaCategory.entries.find {
            it.firestoreKey.equals(secondaryCatStr, ignoreCase = true)
        } ?: decodedCoverMeta.secondaryCategory ?: baseSeries?.secondaryCategory

        val resolvedTitle = (seriesFields["title"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
            ?: baseSeries?.title
            ?: seriesId
        val resolvedTagline = (seriesFields["tagline"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
            ?: baseSeries?.tagline
            ?: resolvedTitle
        val resolvedDesc = (seriesFields["description"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
            ?: baseSeries?.description
            ?: resolvedTitle
        val resolvedRating = readDoubleField(seriesFields, "rating")
            ?: baseSeries?.rating
            ?: 0.0
        val rawYear = readLongField(seriesFields, "releaseYear", -1L).toInt()
        val resolvedReleaseYear = (if (rawYear > 0) rawYear else (decodedCoverMeta.releaseYear ?: baseSeries?.releaseYear ?: 0))
            .coerceAtLeast(0)
        val resolvedFeatured = (seriesFields["isFeatured"] as? Boolean)
            ?: baseSeries?.isFeatured
            ?: false
        val resolvedExclusive = (seriesFields["isExclusive"] as? Boolean)
            ?: baseSeries?.isExclusive
            ?: false
        val rawViews = readLongField(seriesFields, "viewsCount", -1L)
        val remoteViewsCount = (if (rawViews >= 0L) rawViews else (decodedCoverMeta.viewsCount ?: 0L)).coerceAtLeast(0L)
        val resolvedViewsCount = maxOf(remoteViewsCount, baseSeries?.viewsCount ?: 0L)
        val resolvedViewsLabel = (seriesFields["viewsCountLabel"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
            ?: baseSeries?.viewsCountLabel
            ?: ""
        val resolvedDirector = (seriesFields["director"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
            ?: baseSeries?.director
            ?: "إخراج Drama Plus"
        val resolvedAgeRating = (seriesFields["ageRating"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
            ?: decodedCoverMeta.ageRating
            ?: baseSeries?.ageRating
            ?: "+13"
        val remoteCastList = (seriesFields["cast"] as? List<*>)
            ?.mapNotNull { (it as? String)?.trim()?.takeIf { s -> s.isNotEmpty() } }
            ?.takeIf { it.isNotEmpty() }
        val resolvedCast = remoteCastList
            ?: baseSeries?.cast
            ?: listOf("نخبة نجوم Drama Plus")
        val rawPublishedAt = readLongField(seriesFields, "publishedAtEpochMs", -1L)
        val rawUpdatedAt = readLongField(seriesFields, "updatedAtEpochMs", -1L)
        val resolvedPublishedAtMs = when {
            rawPublishedAt > 0L -> rawPublishedAt
            rawUpdatedAt > 0L -> rawUpdatedAt
            else -> parsedRemoteEpisodes.maxOfOrNull { it.updatedAtEpochMs } ?: baseSeries?.publishedAtEpochMs ?: 0L
        }
        val resolvedPublicationStatus = (seriesFields["publicationStatus"] as? String)?.trim()
            ?.takeIf { it in ALLOWED_PUBLICATION_STATUSES }
            ?: if ((seriesFields["isPublished"] as? Boolean) == true) "published" else (baseSeries?.publicationStatus ?: "draft")
        val resolvedIsPublished = (seriesFields["isPublished"] as? Boolean) == true &&
            resolvedPublicationStatus == "published"
        val resolvedPublicCatalogEligible = (seriesFields["publicCatalogEligible"] as? Boolean) == true &&
            resolvedIsPublished
        val resolvedRightsExpireAtMs = readLongField(seriesFields, "rightsExpireAtEpochMs", 0L)
        val resolvedRightsHolder = (seriesFields["rightsHolder"] as? String)?.trim()
            ?: baseSeries?.rightsHolder
            ?: ""
        val resolvedLicenseType = (seriesFields["licenseType"] as? String)?.trim()
            ?: baseSeries?.licenseType
            ?: ""
        val resolvedPubEpsCount = readLongField(seriesFields, "publishedEpisodesCount", mergedEpisodes.size.toLong())
            .toInt()
            .coerceAtLeast(0)
        val resolvedAudEpsCount = readLongField(
            seriesFields,
            "publishedToAudienceEpisodesCount",
            if (resolvedIsPublished) resolvedPubEpsCount.toLong() else 0L
        ).toInt().coerceAtLeast(0)

        return ShortSeries(
            id = seriesId,
            title = resolvedTitle,
            tagline = resolvedTagline,
            description = resolvedDesc,
            category = resolvedCategory,
            secondaryCategory = resolvedSecondaryCategory,
            rating = resolvedRating,
            releaseYear = resolvedReleaseYear,
            coverResId = resolvedCoverResId,
            coverImageUrl = resolvedCoverImageUrl,
            cast = resolvedCast,
            director = resolvedDirector,
            ageRating = resolvedAgeRating,
            viewsCount = resolvedViewsCount,
            viewsCountLabel = resolvedViewsLabel,
            publishedAtEpochMs = resolvedPublishedAtMs,
            publicationStatus = resolvedPublicationStatus,
            publicCatalogEligible = resolvedPublicCatalogEligible,
            rightsExpireAtEpochMs = resolvedRightsExpireAtMs,
            rightsHolder = resolvedRightsHolder,
            licenseType = resolvedLicenseType,
            publishedEpisodesCount = resolvedPubEpsCount,
            publishedToAudienceEpisodesCount = resolvedAudEpsCount,
            isFeatured = resolvedFeatured,
            isExclusive = resolvedExclusive,
            firestoreDocumentPath = "series/$seriesId",
            episodes = mergedEpisodes
        )
    }

    /**
     * Dedicated Admin-only catalog loader that retrieves all series (including `draft`, `publishing`,
     * `unpublishing`, and expired series) strictly for the Admin Dashboard without ever mixing them
     * into the public viewer catalog.
     */
    suspend fun fetchAdminSeriesCatalogWithResult(baseCatalog: List<ShortSeries> = emptyList()): CatalogSyncResult {
        val verified = getCachedAdminVerification()
        if (!verified.isVerifiedAdmin || verified.uid.isNullOrBlank()) {
            lastAdminSeriesCatalog = emptyList()
            return CatalogSyncResult(
                series = emptyList(),
                isSuccess = false,
                errorMessage = "غير مصرح: عرض بيانات الإدارة يتطلب صلاحية مشرف موثقة",
                adminSeries = emptyList()
            )
        }
        val isRobolectricWithoutEmulator = overrideFirestore == null &&
            Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
        val db = firestoreOrNull
        if (customAdminSeriesRecordsProvider == null && (db == null || isRobolectricWithoutEmulator)) {
            return CatalogSyncResult(
                series = getAdminSeriesCatalog(),
                isSuccess = db != null,
                errorMessage = if (db == null) "قاعدة البيانات السحابية غير مهيأة" else null,
                adminSeries = getAdminSeriesCatalog()
            )
        }
        return try {
            val adminList = fetchAdminSeriesCatalogInternal(db, baseCatalog)
            lastAdminSeriesCatalog = adminList
            CatalogSyncResult(
                series = adminList,
                isSuccess = true,
                errorMessage = null,
                adminSeries = adminList
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "series")
            lastAdminSeriesCatalog = emptyList()
            CatalogSyncResult(
                series = emptyList(),
                isSuccess = false,
                errorMessage = e.message ?: "تعذر جلب كتالوج الإدارة",
                adminSeries = emptyList()
            )
        }
    }

    suspend fun fetchAdminSeriesCatalog(baseCatalog: List<ShortSeries> = emptyList()): List<ShortSeries> {
        return fetchAdminSeriesCatalogWithResult(baseCatalog).adminSeries
    }

    private suspend fun fetchAdminSeriesCatalogInternal(
        db: FirebaseFirestore?,
        baseCatalog: List<ShortSeries>
    ): List<ShortSeries> {
        val verified = getCachedAdminVerification()
        if (!verified.isVerifiedAdmin || verified.uid.isNullOrBlank()) {
            lastAdminSeriesCatalog = emptyList()
            return emptyList()
        }
        val customAdminProvider = customAdminSeriesRecordsProvider
        val rawAdminRecords: List<RawFirestoreSeriesRecord> = if (customAdminProvider != null) {
            customAdminProvider().filterNot { isLegacyDemoSeriesMap(it.id, it.fields) }
        } else {
            val activeDb = db ?: return emptyList()
            val adminSeriesDocs = kotlinx.coroutines.withTimeout(6_000L) {
                activeDb.collection("series").get().await().documents
            }.filterNot { isLegacyDemoSeriesDoc(it) }

            adminSeriesDocs.mapNotNull { doc ->
                val sId = doc.id.trim()
                if (sId.isEmpty()) return@mapNotNull null
                val epDocs = runCatching {
                    activeDb.collection("series")
                        .document(sId)
                        .collection("episodes")
                        .get()
                        .await()
                        .documents
                }.getOrDefault(emptyList())
                    .filterNot { isLegacyDemoEpisodeDoc(it) }
                    .map { epDoc ->
                        RawFirestoreEpisodeRecord(
                            id = epDoc.id.trim(),
                            seriesId = sId,
                            fields = epDoc.data.orEmpty()
                        )
                    }
                RawFirestoreSeriesRecord(
                    id = sId,
                    fields = doc.data.orEmpty(),
                    episodes = epDocs
                )
            }
        }

        val baseById = baseCatalog.associateBy { it.id.trim() }
        return rawAdminRecords.mapNotNull { record ->
            val seriesId = record.id.trim()
            if (seriesId.isEmpty()) return@mapNotNull null
            buildShortSeriesFromRawRecord(
                seriesId = seriesId,
                seriesFields = record.fields,
                allRemoteEpRecords = record.episodes,
                baseSeries = baseById[seriesId],
                requirePublishedEpisodesOnly = false
            )
        }
    }

    fun hasActiveCloudSyncConfiguration(): Boolean {
        val hasCustomCloudProviders = simulatedSyncResultOverride != null ||
            simulatedPublicQ1ExceptionForTest != null ||
            customPublicQ1RecordsProvider != null ||
            customSeriesEpisodesQ3RecordsProvider != null ||
            customAdminSeriesRecordsProvider != null ||
            customCollectionGroupEpisodeDocsProvider != null
        val isRobolectricWithoutEmulator = overrideFirestore == null &&
            Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
        return !isRobolectricWithoutEmulator || hasCustomCloudProviders
    }

    private fun isMissingIndexPreconditionException(e: Throwable): Boolean {
        val fsEx = e as? com.google.firebase.firestore.FirebaseFirestoreException
        if (fsEx?.code == com.google.firebase.firestore.FirebaseFirestoreException.Code.FAILED_PRECONDITION) {
            return true
        }
        val msg = e.message.orEmpty()
        return msg.contains("FAILED_PRECONDITION", ignoreCase = true) ||
            msg.contains("requires an index", ignoreCase = true)
    }

    private fun isPermissionDeniedFirestoreException(e: Throwable): Boolean {
        val fsEx = e as? com.google.firebase.firestore.FirebaseFirestoreException
        if (fsEx?.code == com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED) {
            return true
        }
        val msg = e.message.orEmpty()
        return msg.contains("PERMISSION_DENIED", ignoreCase = true) ||
            msg.contains("Missing or insufficient permissions", ignoreCase = true)
    }

    private fun mapCatalogFirestoreExceptionToArabicMessage(e: Throwable): String {
        return when {
            isMissingIndexPreconditionException(e) ->
                "جاري تهيئة فهارس مكتبة المسلسلات السحابية؛ يرجى المحاولة مرة أخرى بعد قليل."
            isPermissionDeniedFirestoreException(e) ->
                "تعذر تحميل مكتبة المسلسلات بسبب قيود الصلاحيات أو عدم تطابق وقت الجهاز مع الخادم."
            e is kotlinx.coroutines.TimeoutCancellationException ->
                "انتهت مهلة الاتصال بخادم المسلسلات؛ يرجى التحقق من اتصال الإنترنت."
            else ->
                e.message?.takeIf { it.isNotBlank() && !it.contains("FAILED_PRECONDITION") && !it.contains("PERMISSION_DENIED") }
                    ?: "تعذر مزامنة الكتالوج السحابي حالياً؛ تحقق من الاتصال وأعد المحاولة."
        }
    }

    suspend fun fetchRemoteSeriesCatalogOverlayWithResult(baseCatalog: List<ShortSeries>): CatalogSyncResult {
        lastFetchSubcollectionQueriesCounter.set(0)
        simulatedSyncResultOverride?.let { simulated ->
            val verified = getCachedAdminVerification()
            val effectiveAdminSeries = if (verified.isVerifiedAdmin && !verified.uid.isNullOrBlank()) {
                simulated.adminSeries
            } else {
                emptyList()
            }
            lastAdminSeriesCatalog = effectiveAdminSeries
            return simulated.copy(adminSeries = effectiveAdminSeries)
        }
        val hasCustomCloudProviders = customPublicQ1RecordsProvider != null ||
            simulatedPublicQ1ExceptionForTest != null ||
            customSeriesEpisodesQ3RecordsProvider != null ||
            customAdminSeriesRecordsProvider != null ||
            customCollectionGroupEpisodeDocsProvider != null
        val isRobolectricWithoutEmulator = overrideFirestore == null &&
            Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
        if (isRobolectricWithoutEmulator && !hasCustomCloudProviders) {
            return CatalogSyncResult(
                series = emptyList(),
                isSuccess = true,
                errorMessage = null,
                adminSeries = emptyList()
            )
        }
        val db = firestoreOrNull
        if (db == null && !hasCustomCloudProviders) {
            return CatalogSyncResult(
                series = emptyList(),
                isSuccess = false,
                errorMessage = "قاعدة البيانات السحابية غير مهيأة",
                adminSeries = emptyList()
            )
        }
        val currentUser = authOrNull?.currentUser
        if (currentUser != null && !isRobolectricWithoutEmulator) {
            runCatching { currentUser.getIdToken(false).await() }
        }
        val verifiedAdmin = getCachedAdminVerification()
        val isCallerAdmin = verifiedAdmin.isVerifiedAdmin && !verifiedAdmin.uid.isNullOrBlank()
        val isCallerPrimaryOwner = isCallerAdmin &&
            verifiedAdmin.isPrimaryOwner &&
            verifiedAdmin.role == AdminRole.OWNER
        if (isCallerPrimaryOwner && !isRobolectricWithoutEmulator && db != null && !hasCompletedLegacyDemoPurgeInSession) {
            purgeLegacyDemoDocumentsIfAdmin()
        } else if (!isCallerAdmin) {
            lastAdminSeriesCatalog = emptyList()
        }

        // Load separatedAdminCatalog independently for verified admins so that even if public Q1
        // encounters a missing composite index (FAILED_PRECONDITION), the Admin Dashboard catalog
        // still loads and can derive public-eligible series without weakening security rules.
        val separatedAdminCatalog = if (isCallerAdmin && (customAdminSeriesRecordsProvider != null || (!isRobolectricWithoutEmulator && db != null))) {
            runCatching {
                fetchAdminSeriesCatalogInternal(db, baseCatalog)
            }.getOrDefault(emptyList()).also {
                lastAdminSeriesCatalog = it
            }
        } else {
            if (!isCallerAdmin) {
                lastAdminSeriesCatalog = emptyList()
            }
            emptyList()
        }

        return try {
            var estimatedServerNowMs = resolveEstimatedServerNowMs()
            var queryThresholdMs = resolveServerAlignedQueryTimestampMs()

            suspend fun executeLiveQ1Query(thresholdMs: Long): List<RawFirestoreSeriesRecord> {
                val activeDb = db ?: return emptyList()
                val docs = kotlinx.coroutines.withTimeout(6_000L) {
                    activeDb.collection("series")
                        .whereEqualTo("publicCatalogEligible", true)
                        .whereEqualTo("isPublished", true)
                        .whereEqualTo("publicationStatus", "published")
                        .whereGreaterThan("rightsExpireAtEpochMs", thresholdMs)
                        .get()
                        .await()
                        .documents
                }
                return docs.filterNot { isLegacyDemoSeriesDoc(it) }.map { doc ->
                    RawFirestoreSeriesRecord(
                        id = doc.id.trim(),
                        fields = doc.data.orEmpty()
                    )
                }
            }

            // Public Catalog Query Q1: Always strictly filtered for public viewers AND admins alike.
            // Zero unfiltered fallback when Q1 returns empty.
            var q1IndexFallbackProducedEmptyCatalog = false
            val q1SeriesRecords: List<RawFirestoreSeriesRecord> = try {
                simulatedPublicQ1ExceptionForTest?.let { throw it }
                when {
                    customPublicQ1RecordsProvider != null -> {
                        customPublicQ1RecordsProvider!!(queryThresholdMs)
                            .filter { rec ->
                                val f = rec.fields
                                (f["publicCatalogEligible"] as? Boolean) == true &&
                                    (f["isPublished"] as? Boolean) == true &&
                                    (f["publicationStatus"] as? String)?.trim() == "published" &&
                                    readLongField(f, "rightsExpireAtEpochMs", 0L) > queryThresholdMs
                            }
                    }
                    isRobolectricWithoutEmulator || db == null -> emptyList()
                    else -> executeLiveQ1Query(queryThresholdMs)
                }
            } catch (q1Err: CancellationException) {
                throw q1Err
            } catch (q1Err: Exception) {
                when {
                    isMissingIndexPreconditionException(q1Err) -> {
                        handleFirestoreError(q1Err, OperationType.LIST, "series[Q1_INDEX]")
                        if (isCallerAdmin && separatedAdminCatalog.isNotEmpty()) {
                            // Admin already loaded the authorized admin series list via single-collection read.
                            // Convert only strictly public-eligible series into Q1 records.
                            separatedAdminCatalog.filter { s ->
                                s.publicCatalogEligible &&
                                    s.publicationStatus == "published" &&
                                    s.rightsExpireAtEpochMs > queryThresholdMs &&
                                    s.publishedEpisodesCount >= 1 &&
                                    s.publishedToAudienceEpisodesCount == s.publishedEpisodesCount
                            }.map { s ->
                                RawFirestoreSeriesRecord(
                                    id = s.id,
                                    fields = mapOf(
                                        "seriesId" to s.id,
                                        "title" to s.title,
                                        "tagline" to s.tagline,
                                        "description" to s.description,
                                        "category" to s.category.firestoreKey,
                                        "secondaryCategory" to s.secondaryCategory?.firestoreKey,
                                        "coverKey" to encodeSeriesCoverKey(s),
                                        "coverImageUrl" to s.coverImageUrl,
                                        "rating" to s.rating,
                                        "releaseYear" to s.releaseYear.toLong(),
                                        "cast" to s.cast,
                                        "director" to s.director,
                                        "ageRating" to s.ageRating,
                                        "viewsCount" to s.viewsCount,
                                        "viewsCountLabel" to s.viewsCountLabel,
                                        "isFeatured" to s.isFeatured,
                                        "isExclusive" to s.isExclusive,
                                        "isPublished" to true,
                                        "publicationStatus" to "published",
                                        "publicCatalogEligible" to true,
                                        "rightsExpireAtEpochMs" to s.rightsExpireAtEpochMs,
                                        "rightsHolder" to s.rightsHolder,
                                        "licenseType" to s.licenseType,
                                        "publishedEpisodesCount" to s.publishedEpisodesCount.toLong(),
                                        "publishedToAudienceEpisodesCount" to s.publishedToAudienceEpisodesCount.toLong()
                                    ),
                                    episodes = s.episodes.map { ep ->
                                        RawFirestoreEpisodeRecord(
                                            id = ep.id,
                                            seriesId = s.id,
                                            fields = mapOf(
                                                "episodeId" to ep.id,
                                                "seriesId" to s.id,
                                                "episodeNumber" to ep.episodeNumber.toLong(),
                                                "title" to ep.title,
                                                "synopsis" to ep.synopsis,
                                                "durationLabel" to ep.durationLabel,
                                                "durationSeconds" to ep.durationSeconds.toLong(),
                                                "videoUrl" to ep.effectiveVideoUrl,
                                                "viewsLabel" to ep.viewsLabel,
                                                "isPublished" to true,
                                                "seriesIsPublished" to true,
                                                "isLockedByDefault" to false,
                                                "unlockCostCoins" to 0L,
                                                "updatedAtEpochMs" to estimatedServerNowMs
                                            )
                                        )
                                    }
                                )
                            }
                        } else {
                            // Missing composite index on an empty or not-yet-indexed database:
                            // Do not crash or show raw FAILED_PRECONDITION; allow clean Empty State when no series exist.
                            q1IndexFallbackProducedEmptyCatalog = true
                            emptyList()
                        }
                    }
                    isPermissionDeniedFirestoreException(q1Err) && !isRobolectricWithoutEmulator && db != null -> {
                        // A PERMISSION_DENIED on Q1 occurs if the device clock is behind server time
                        // (so queryThresholdMs <= request.time.toMillis()) or if the auth token needs refresh.
                        if (currentUser != null) {
                            runCatching { currentUser.getIdToken(true).await() }
                        }
                        calibrateServerClockLive()
                        estimatedServerNowMs = resolveEstimatedServerNowMs()
                        queryThresholdMs = maxOf(
                            resolveServerAlignedQueryTimestampMs(),
                            System.currentTimeMillis() + CALIBRATION_TTL_MS
                        )
                        executeLiveQ1Query(queryThresholdMs)
                    }
                    else -> throw q1Err
                }
            }

            val rawQ1Ids = q1SeriesRecords
                .filterNot { isLegacyDemoSeriesMap(it.id, it.fields) }
                .map { it.id.trim() }
                .filter { it.isNotEmpty() }
                .toSet()

            val eligibleRemoteSeriesById = q1SeriesRecords
                .filter { rec ->
                    isSeriesMapEligibleForPublicCatalog(
                        seriesId = rec.id,
                        fields = rec.fields,
                        authorizedQ1SeriesIds = rawQ1Ids,
                        estimatedServerNowMs = estimatedServerNowMs
                    )
                }
                .associateBy { it.id.trim() }

            // If Q1 returns empty (or no document passes strict public eligibility), return an empty public catalog.
            // Never fall back to baseCatalog or unfiltered /series queries.
            if (eligibleRemoteSeriesById.isEmpty()) {
                return CatalogSyncResult(
                    series = emptyList(),
                    isSuccess = true,
                    errorMessage = if (q1IndexFallbackProducedEmptyCatalog && baseCatalog.isNotEmpty()) {
                        "جاري تهيئة فهارس مكتبة المسلسلات السحابية؛ يرجى المحاولة مرة أخرى بعد قليل."
                    } else {
                        null
                    },
                    adminSeries = separatedAdminCatalog
                )
            }

            val baseById = baseCatalog.associateBy { it.id.trim() }

            var collectionGroupSucceeded = false
            val groupEpisodeRecords: List<RawFirestoreEpisodeRecord> = try {
                val customProvider = customCollectionGroupEpisodeDocsProvider
                if (customProvider != null && db != null) {
                    val docs = customProvider(db).filterNot { isLegacyDemoEpisodeDoc(it) }
                    collectionGroupSucceeded = true
                    docs.map { doc ->
                        val sId = doc.getString("seriesId")?.trim()?.takeIf { it.isNotEmpty() }
                            ?: doc.reference.parent.parent?.id?.trim().orEmpty()
                        RawFirestoreEpisodeRecord(
                            id = doc.id.trim(),
                            seriesId = sId,
                            fields = doc.data.orEmpty()
                        )
                    }
                } else {
                    // Do not call unfiltered db.collectionGroup("episodes").get() on live Firestore
                    // because firestore.rules requires isPublished == true && seriesIsPublished == true
                    // on /series/{seriesId}/episodes/{episodeId} subcollections (Q3).
                    collectionGroupSucceeded = false
                    emptyList()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                collectionGroupSucceeded = false
                emptyList()
            }

            // Group episodes from collectionGroup by seriesId once in memory (O(E) instead of O(N * E)),
            // accepting ONLY episodes belonging to Q1-eligible series and marked published.
            val groupEpisodesBySeriesId: Map<String, List<RawFirestoreEpisodeRecord>> =
                groupEpisodeRecords
                    .filter { rec ->
                        val sId = (rec.fields["seriesId"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
                            ?: rec.seriesId.trim()
                        sId in eligibleRemoteSeriesById.keys &&
                            isEpisodeRecordEligibleForPublicCatalog(rec, sId)
                    }
                    .groupBy { rec ->
                        (rec.fields["seriesId"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
                            ?: rec.seriesId.trim()
                    }
                    .filterKeys { it.isNotEmpty() }

            // Strictly iterate ONLY over series IDs authorized by Q1 — never include baseCatalog-only series
            val orderedSeriesIds = eligibleRemoteSeriesById.keys.toList()
            val mergedSeriesList = mutableListOf<ShortSeries>()

            for (seriesId in orderedSeriesIds) {
                val remoteSeriesRecord = eligibleRemoteSeriesById[seriesId] ?: continue
                val baseSeries = baseById[seriesId]
                val matchingGroupRecords = groupEpisodesBySeriesId[seriesId].orEmpty()

                // N+1 Prevention & Strict Q3 Error Propagation:
                // When collectionGroup("episodes") (Q2) succeeded, episodes are already grouped in memory.
                // When Q2 did not succeed, execute per-series Q3 with .whereEqualTo("isPublished", true)
                // and .whereEqualTo("seriesIsPublished", true).
                // IMPORTANT: Do NOT swallow network exceptions in Q3 as emptyList() with isSuccess=true!
                val subcollectionRecords: List<RawFirestoreEpisodeRecord> = if (collectionGroupSucceeded) {
                    emptyList()
                } else if (remoteSeriesRecord.episodes.isNotEmpty() && customSeriesEpisodesQ3RecordsProvider == null) {
                    remoteSeriesRecord.episodes.filter { isEpisodeRecordEligibleForPublicCatalog(it, seriesId) }
                } else {
                    lastFetchSubcollectionQueriesCounter.incrementAndGet()
                    val q3CustomProvider = customSeriesEpisodesQ3RecordsProvider
                    val rawEpRecords = if (q3CustomProvider != null) {
                        q3CustomProvider(seriesId)
                    } else if (db != null && !isRobolectricWithoutEmulator) {
                        val docs = kotlinx.coroutines.withTimeout(6_000L) {
                            db.collection("series")
                                .document(seriesId)
                                .collection("episodes")
                                .whereEqualTo("isPublished", true)
                                .whereEqualTo("seriesIsPublished", true)
                                .get()
                                .await()
                                .documents
                        }
                        docs.map { epDoc ->
                            RawFirestoreEpisodeRecord(
                                id = epDoc.id.trim(),
                                seriesId = seriesId,
                                fields = epDoc.data.orEmpty()
                            )
                        }
                    } else {
                        remoteSeriesRecord.episodes
                    }
                    rawEpRecords.filter { isEpisodeRecordEligibleForPublicCatalog(it, seriesId) }
                }

                val allRemoteEpRecords = if (subcollectionRecords.isEmpty()) {
                    matchingGroupRecords.distinctBy { it.id.trim() }
                } else {
                    (subcollectionRecords + matchingGroupRecords).distinctBy { it.id.trim() }
                }

                val mergedSeries = buildShortSeriesFromRawRecord(
                    seriesId = seriesId,
                    seriesFields = remoteSeriesRecord.fields,
                    allRemoteEpRecords = allRemoteEpRecords,
                    baseSeries = baseSeries,
                    requirePublishedEpisodesOnly = true
                )
                mergedSeriesList.add(mergedSeries)
            }

            // Final post-merge enforcement on the resulting ShortSeries list
            val authorizedQ1FieldsById = eligibleRemoteSeriesById.mapValues { (_, rec) -> rec.fields }
            val finalPublicCatalog = filterPublicCatalogEligibleSeries(
                candidates = mergedSeriesList,
                authorizedQ1FieldsById = authorizedQ1FieldsById,
                estimatedServerNowMs = estimatedServerNowMs
            )

            CatalogSyncResult(
                series = finalPublicCatalog,
                isSuccess = true,
                errorMessage = null,
                adminSeries = separatedAdminCatalog
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "series")
            CatalogSyncResult(
                series = emptyList(),
                isSuccess = false,
                errorMessage = mapCatalogFirestoreExceptionToArabicMessage(e),
                adminSeries = separatedAdminCatalog
            )
        }
    }

    suspend fun fetchRemoteSeriesCatalogOverlay(baseCatalog: List<ShortSeries>): List<ShortSeries> {
        return fetchRemoteSeriesCatalogOverlayWithResult(baseCatalog).series
    }

    /**
     * Restores the signed-in user's WatchProgress records from `/users/{uid}/watch_history/{episodeId}`.
     */
    suspend fun fetchUserWatchHistoryFromFirestore(catalog: List<ShortSeries>): List<WatchProgress> {
        val uid = resolveActiveAuthUid() ?: return emptyList()
        val episodesById = catalog.flatMap { s -> s.episodes.map { ep -> ep.id to (s to ep) } }.toMap()

        if (isRobolectricWithoutEmulatorEnv) {
            return synchronized(inMemoryFirestoreLock) {
                if (isInMemoryUserSuspendedLocked(uid)) return@synchronized emptyList()
                val userMap = inMemoryUserWatchHistoryDocs[uid].orEmpty()
                userMap.entries.mapNotNull { (docId, fields) ->
                    val docUid = (fields["userId"] as? String)?.trim()
                    if (!docUid.isNullOrEmpty() && docUid != uid) return@mapNotNull null
                    val epId = ((fields["episodeId"] as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: docId).trim()
                    val pair = episodesById[epId]
                    val seriesId = (fields["seriesId"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
                        ?: pair?.first?.id
                        ?: return@mapNotNull null
                    val epNum = ((fields["episodeNumber"] as? Number)?.toInt()
                        ?: pair?.second?.episodeNumber
                        ?: 1).coerceAtLeast(1)
                    val posMs = ((fields["positionMs"] as? Number)?.toInt() ?: 0).coerceAtLeast(0)
                    val durMs = ((fields["durationMs"] as? Number)?.toInt() ?: 180_000).coerceAtLeast(1)
                    val updatedAt = (fields["updatedAtEpochMs"] as? Number)?.toLong() ?: System.currentTimeMillis()
                    val fraction = if (posMs <= 0) 0f else (posMs.toFloat() / durMs.toFloat()).coerceIn(0.01f, 1f)
                    val epTitle = pair?.second?.title ?: "الحلقة $epNum"
                    WatchProgress(
                        userId = uid,
                        seriesId = seriesId,
                        episodeId = epId,
                        episodeNumber = epNum,
                        episodeTitle = epTitle,
                        progressFraction = fraction,
                        lastPositionMs = posMs,
                        timestampMillis = updatedAt
                    )
                }.sortedByDescending { it.timestampMillis }
            }
        }

        val db = firestoreOrNull ?: return emptyList()
        return try {
            val snapshot = db.collection("users")
                .document(uid)
                .collection("watch_history")
                .get()
                .await()
            if (snapshot.isEmpty) return emptyList()
            snapshot.documents.mapNotNull { doc ->
                val docUid = doc.getString("userId")?.trim()
                if (!docUid.isNullOrEmpty() && docUid != uid) return@mapNotNull null
                val epId = (doc.getString("episodeId")?.trim()?.takeIf { it.isNotEmpty() } ?: doc.id).trim()
                val pair = episodesById[epId]
                val seriesId = doc.getString("seriesId")?.trim()?.takeIf { it.isNotEmpty() }
                    ?: pair?.first?.id
                    ?: return@mapNotNull null
                val epNum = (doc.getLong("episodeNumber")?.toInt()
                    ?: pair?.second?.episodeNumber
                    ?: 1).coerceAtLeast(1)
                val posMs = (doc.getLong("positionMs")?.toInt() ?: 0).coerceAtLeast(0)
                val durMs = (doc.getLong("durationMs")?.toInt() ?: 180_000).coerceAtLeast(1)
                val updatedAt = doc.getLong("updatedAtEpochMs") ?: System.currentTimeMillis()
                val fraction = if (posMs <= 0) 0f else (posMs.toFloat() / durMs.toFloat()).coerceIn(0.01f, 1f)
                val epTitle = pair?.second?.title ?: "الحلقة $epNum"
                WatchProgress(
                    userId = uid,
                    seriesId = seriesId,
                    episodeId = epId,
                    episodeNumber = epNum,
                    episodeTitle = epTitle,
                    progressFraction = fraction,
                    lastPositionMs = posMs,
                    timestampMillis = updatedAt
                )
            }.sortedByDescending { it.timestampMillis }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "users/$uid/watch_history")
            emptyList()
        }
    }

    /**
     * Restores the signed-in user's favorited series IDs from `/users/{uid}/favorites/{seriesId}`.
     */
    suspend fun fetchUserFavoritesResultFromFirestore(): Result<Set<String>> {
        val uid = resolveActiveAuthUid()
            ?: return Result.failure(SecurityException("لا توجد جلسة مستخدم مسجل لقراءة المفضلة"))

        if (isRobolectricWithoutEmulatorEnv) {
            return synchronized(inMemoryFirestoreLock) {
                simulatedFavoritesReadFailureForTest?.let { return@synchronized Result.failure(it) }
                if (isInMemoryUserSuspendedLocked(uid)) {
                    return@synchronized Result.failure(SecurityException("PERMISSION_DENIED: الحساب موقوف"))
                }
                val userMap = inMemoryUserFavoritesDocs[uid].orEmpty()
                val favIds = userMap.entries.mapNotNull { (docId, fields) ->
                    val docUid = (fields["userId"] as? String)?.trim()
                    if (!docUid.isNullOrEmpty() && docUid != uid) return@mapNotNull null
                    val seriesId = ((fields["seriesId"] as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: docId).trim()
                    seriesId.takeIf { it.isNotEmpty() }
                }.toSet()
                Result.success(favIds)
            }
        }

        val db = firestoreOrNull
            ?: return Result.failure(IllegalStateException("خدمة Firestore غير متاحة"))
        return try {
            val snapshot = db.collection("users")
                .document(uid)
                .collection("favorites")
                .get()
                .await()
            if (snapshot.isEmpty) return Result.success(emptySet())
            val favIds = snapshot.documents.mapNotNull { doc ->
                val docUid = doc.getString("userId")?.trim()
                if (!docUid.isNullOrEmpty() && docUid != uid) return@mapNotNull null
                val seriesId = (doc.getString("seriesId")?.trim()?.takeIf { it.isNotEmpty() } ?: doc.id).trim()
                seriesId.takeIf { it.isNotEmpty() }
            }.toSet()
            Result.success(favIds)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "users/$uid/favorites")
            Result.failure(e)
        }
    }

    /**
     * Restores the signed-in user's liked episode IDs from `/users/{uid}/likes/{episodeId}`
     * with explicit `Result<Set<String>>` so callers can distinguish an empty cloud like set
     * from a failed read or unauthenticated state.
     */
    suspend fun fetchUserLikedEpisodesResultFromFirestore(): Result<Set<String>> {
        val uid = resolveActiveAuthUid()
            ?: return Result.failure(SecurityException("لا توجد جلسة مستخدم مسجل لقراءة الإعجابات"))

        if (isRobolectricWithoutEmulatorEnv) {
            return synchronized(inMemoryFirestoreLock) {
                val userMap = inMemoryUserLikesDocs[uid].orEmpty()
                val likedIds = userMap.entries.mapNotNull { (docId, fields) ->
                    val docUid = (fields["userId"] as? String)?.trim()
                    if (!docUid.isNullOrEmpty() && docUid != uid) return@mapNotNull null
                    val isLiked = (fields["isLiked"] as? Boolean) ?: true
                    if (!isLiked) return@mapNotNull null
                    ((fields["episodeId"] as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: docId).trim()
                }.filter { it.isNotEmpty() }.toSet()
                Result.success(likedIds)
            }
        }

        val db = firestoreOrNull
            ?: return Result.failure(IllegalStateException("Cloud Firestore غير مهيأ"))
        return try {
            val snapshot = db.collection("users")
                .document(uid)
                .collection("likes")
                .get()
                .await()
            val likedIds = snapshot.documents.mapNotNull { doc ->
                val docUid = doc.getString("userId")?.trim()
                if (!docUid.isNullOrEmpty() && docUid != uid) return@mapNotNull null
                val isLiked = doc.getBoolean("isLiked") ?: true
                if (!isLiked) return@mapNotNull null
                (doc.getString("episodeId")?.trim()?.takeIf { it.isNotEmpty() } ?: doc.id).trim()
            }.filter { it.isNotEmpty() }.toSet()
            Result.success(likedIds)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "users/$uid/likes")
            Result.failure(e)
        }
    }

    /**
     * Restores the signed-in user's liked episode IDs from `/users/{uid}/likes/{episodeId}`.
     */
    suspend fun fetchUserLikedEpisodesFromFirestore(): Set<String> {
        return fetchUserLikedEpisodesResultFromFirestore().getOrDefault(emptySet())
    }

    /**
     * Reads the verified public like counter for a single episode from `/episode_stats/{episodeId}`
     * (`allow get, list: if true` in `firestore.rules`).
     * - Returns `Result.success(likesCount)` when the document exists with a valid non-negative integer.
     * - Returns `Result.success(null)` when the document does not exist yet (no likes recorded; never fabricates 1240).
     * - Returns `Result.failure(e)` when the Firestore query fails.
     */
    suspend fun fetchEpisodeLikeCountFromFirestore(episodeId: String): Result<Int?> {
        val cleanEpId = episodeId.trim()
        if (cleanEpId.isEmpty() || cleanEpId.length > 128) {
            return Result.failure(IllegalArgumentException("معرف الحلقة غير صالح"))
        }
        if (isRobolectricWithoutEmulatorEnv) {
            return synchronized(inMemoryFirestoreLock) {
                val statsDoc = inMemoryEpisodeStatsDocs[cleanEpId] ?: return@synchronized Result.success(null)
                val count = readIntegralLongExact(statsDoc["likesCount"])?.toInt()
                    ?: return@synchronized Result.failure(IllegalStateException("قيمة likesCount غير صالحة في episode_stats/$cleanEpId"))
                if (count < 0) {
                    return@synchronized Result.failure(IllegalStateException("قيمة likesCount سالبة في episode_stats/$cleanEpId"))
                }
                Result.success(count)
            }
        }
        val db = firestoreOrNull
            ?: return Result.failure(IllegalStateException("Cloud Firestore غير مهيأ"))
        return try {
            val snap = db.collection("episode_stats").document(cleanEpId).get().await()
            if (!snap.exists()) {
                Result.success(null)
            } else {
                val rawCount = readIntegralLongExact(snap.data?.get("likesCount"))?.toInt()
                    ?: return Result.failure(IllegalStateException("قيمة likesCount غير صالحة في episode_stats/$cleanEpId"))
                if (rawCount < 0) {
                    return Result.failure(IllegalStateException("قيمة likesCount سالبة في episode_stats/$cleanEpId"))
                }
                Result.success(rawCount)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "episode_stats/$cleanEpId")
            Result.failure(e)
        }
    }

    /**
     * Reads all verified public `/episode_stats/{episodeId}` counters (`allow get, list: if true`).
     * Never fabricates synthetic numbers (such as 1240) for episodes without an `/episode_stats` document.
     */
    suspend fun fetchAllEpisodeStatsMapFromFirestore(): Result<Map<String, Int>> {
        if (isRobolectricWithoutEmulatorEnv) {
            return synchronized(inMemoryFirestoreLock) {
                val result = LinkedHashMap<String, Int>()
                for ((epId, doc) in inMemoryEpisodeStatsDocs) {
                    val count = readIntegralLongExact(doc["likesCount"])?.toInt()
                    if (count != null && count >= 0) {
                        result[epId] = count
                    }
                }
                Result.success(result)
            }
        }
        val db = firestoreOrNull
            ?: return Result.failure(IllegalStateException("Cloud Firestore غير مهيأ"))
        return try {
            val snap = db.collection("episode_stats").get().await()
            val result = LinkedHashMap<String, Int>()
            for (doc in snap.documents) {
                val epId = (doc.getString("episodeId")?.trim()?.takeIf { it.isNotEmpty() } ?: doc.id).trim()
                val count = readIntegralLongExact(doc.data?.get("likesCount"))?.toInt()
                if (epId.isNotEmpty() && count != null && count >= 0) {
                    result[epId] = count
                }
            }
            Result.success(result)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "episode_stats")
            Result.failure(e)
        }
    }

    private fun parsePublicAppStatusFromMap(
        data: Map<String, Any?>,
        defaultAds: AppAdsAndSettingsConfig
    ): PublicAppStatusSnapshot {
        val maintenance = (data["maintenanceMode"] as? Boolean) ?: defaultAds.maintenanceMode
        val forceUpdate = (data["forceUpdateRequired"] as? Boolean) ?: defaultAds.forceUpdateRequired
        val minVersion = (data["minSupportedVersion"] as? String)?.takeIf { it.isNotBlank() }
            ?: defaultAds.minSupportedVersion
        val banner = (data["announcementBanner"] as? String) ?: defaultAds.announcementBanner
        val catalogTs = readIntegralLongExact(data["catalogUpdatedAtEpochMs"])
        val updatedAt = readIntegralLongExact(data["updatedAtEpochMs"]) ?: 0L
        val updatedBy = data["updatedByUid"] as? String
        return PublicAppStatusSnapshot(
            maintenanceMode = maintenance,
            forceUpdateRequired = forceUpdate,
            minSupportedVersion = minVersion,
            announcementBanner = banner,
            catalogUpdatedAtEpochMs = catalogTs,
            updatedAtEpochMs = updatedAt,
            updatedByUid = updatedBy,
            documentExists = true
        )
    }

    private fun parseAdminSettingsFromMap(
        data: Map<String, Any?>,
        defaultSub: SubscriptionPlanConfig,
        defaultAds: AppAdsAndSettingsConfig
    ): AdminSettingsSnapshot {
        val monthly = (data["monthlyPriceUsd"] as? Number)?.toDouble() ?: defaultSub.monthlyPriceUsd
        val annual = (data["annualPriceUsd"] as? Number)?.toDouble() ?: defaultSub.annualPriceUsd
        val trialDays = readIntegralLongExact(data["freeTrialDays"])?.toInt() ?: defaultSub.freeTrialDays
        val adFree = (data["premiumAdFreeEnabled"] as? Boolean) ?: defaultSub.premiumAdFreeEnabled
        val ultraHd = (data["premiumUltraHdEnabled"] as? Boolean) ?: defaultSub.premiumUltraHdEnabled
        val earlyAccess = (data["premiumEarlyAccessEnabled"] as? Boolean) ?: defaultSub.premiumEarlyAccessEnabled
        val offlineDownload = (data["premiumOfflineDownloadEnabled"] as? Boolean) ?: defaultSub.premiumOfflineDownloadEnabled
        val vipBadge = (data["vipBadgeLabel"] as? String)?.takeIf { it.isNotBlank() } ?: defaultSub.vipBadgeLabel
        val sub = defaultSub.copy(
            monthlyPriceUsd = monthly,
            annualPriceUsd = annual,
            freeTrialDays = trialDays.coerceAtLeast(0),
            premiumAdFreeEnabled = adFree,
            premiumUltraHdEnabled = ultraHd,
            premiumEarlyAccessEnabled = earlyAccess,
            premiumOfflineDownloadEnabled = offlineDownload,
            vipBadgeLabel = vipBadge
        )
        val adsEnabled = (data["adsEnabled"] as? Boolean) ?: defaultAds.adsEnabled
        val bannerAds = (data["bannerAdsEnabled"] as? Boolean) ?: defaultAds.bannerAdsEnabled
        val preRollAds = (data["preRollVideoAdsEnabled"] as? Boolean) ?: defaultAds.preRollVideoAdsEnabled
        val freq = (readIntegralLongExact(data["interstitialFrequencyEpisodes"])?.toInt()
            ?: defaultAds.interstitialFrequencyEpisodes).coerceAtLeast(1)
        val provider = (data["adNetworkProviderLabel"] as? String)?.takeIf { it.isNotBlank() }
            ?: defaultAds.adNetworkProviderLabel
        val updatedAt = readIntegralLongExact(data["updatedAtEpochMs"]) ?: 0L
        val updatedBy = data["updatedByUid"] as? String
        return AdminSettingsSnapshot(
            subscriptionConfig = sub,
            adsEnabled = adsEnabled,
            bannerAdsEnabled = bannerAds,
            preRollVideoAdsEnabled = preRollAds,
            interstitialFrequencyEpisodes = freq,
            adNetworkProviderLabel = provider,
            updatedAtEpochMs = updatedAt,
            updatedByUid = updatedBy,
            documentExists = true
        )
    }

    /**
     * Reads `/app_config/public_status` which is publicly accessible (`allow get: if true`)
     * to Guests, regular signed-in users, Moderators, and Admins.
     * - Returns `Result.success(null)` if the document does not exist (caller uses safe defaults).
     * - Returns `Result.failure(e)` if the read itself fails (never masking a read error as success).
     */
    suspend fun fetchPublicAppStatusFromFirestore(
        defaultAds: AppAdsAndSettingsConfig = AppAdsAndSettingsConfig()
    ): Result<PublicAppStatusSnapshot?> {
        if (isRobolectricWithoutEmulatorEnv) {
            simulatedPublicStatusReadFailureForTest?.let { return Result.failure(it) }
            val stored = getStoredPublicStatusDocument() ?: return Result.success(null)
            return Result.success(parsePublicAppStatusFromMap(stored, defaultAds))
        }
        val db = firestoreOrNull
            ?: return Result.failure(IllegalStateException("Cloud Firestore غير مهيأ"))
        return try {
            val doc = db.collection("app_config").document("public_status").get().await()
            if (!doc.exists()) {
                Result.success(null)
            } else {
                val data = doc.data ?: emptyMap()
                Result.success(parsePublicAppStatusFromMap(data, defaultAds))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "app_config/public_status")
            Result.failure(e)
        }
    }

    /**
     * Reads `/app_config/admin_settings` strictly when the current caller is a verified Admin or Owner
     * (`isAdmin()` in `firestore.rules`, i.e. `enabled == true && role in ['owner', 'admin']`).
     * - Never queries `/app_config/admin_settings` for Guests, regular users, or Moderators.
     * - Returns `Result.success(null)` if the document does not exist (caller uses safe defaults).
     * - Returns `Result.failure(e)` if the caller is unauthorized or if the Firestore read fails.
     */
    suspend fun fetchAdminAppSettingsFromFirestore(
        defaultSub: SubscriptionPlanConfig = SubscriptionPlanConfig(),
        defaultAds: AppAdsAndSettingsConfig = AppAdsAndSettingsConfig()
    ): Result<AdminSettingsSnapshot?> {
        val verified = getCachedAdminVerification()
        val isAuthorizedAdmin = verified.isVerifiedAdmin &&
            verified.role.hasAdminDashboardAccess &&
            !verified.uid.isNullOrBlank()
        if (!isAuthorizedAdmin) {
            return Result.failure(
                SecurityException("رفض الوصول: قراءة /app_config/admin_settings مقصورة على الأدمن أو المالك الموثق فقط")
            )
        }
        if (isRobolectricWithoutEmulatorEnv) {
            simulatedAdminSettingsReadFailureForTest?.let { return Result.failure(it) }
            val stored = getStoredAdminSettingsDocument() ?: return Result.success(null)
            return Result.success(parseAdminSettingsFromMap(stored, defaultSub, defaultAds))
        }
        val db = firestoreOrNull
            ?: return Result.failure(IllegalStateException("Cloud Firestore غير مهيأ"))
        return try {
            val doc = db.collection("app_config").document("admin_settings").get().await()
            if (!doc.exists()) {
                Result.success(null)
            } else {
                val data = doc.data ?: emptyMap()
                Result.success(parseAdminSettingsFromMap(data, defaultSub, defaultAds))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "app_config/admin_settings")
            Result.failure(e)
        }
    }

    /**
     * Restores app configuration with strict separation between:
     * 1. `/app_config/public_status` — always read for everyone (including Guests and regular users).
     * 2. `/app_config/admin_settings` — read ONLY when the caller is a verified Admin/Owner (`isAdmin()`).
     */
    suspend fun fetchSeparatedAppConfigFromFirestore(
        defaultSub: SubscriptionPlanConfig = SubscriptionPlanConfig(),
        defaultAds: AppAdsAndSettingsConfig = AppAdsAndSettingsConfig()
    ): AppConfigSyncResult {
        val publicResult = fetchPublicAppStatusFromFirestore(defaultAds)
        val verified = getCachedAdminVerification()
        val isAuthorizedAdmin = verified.isVerifiedAdmin &&
            verified.role.hasAdminDashboardAccess &&
            !verified.uid.isNullOrBlank()
        val adminResult = if (isAuthorizedAdmin) {
            fetchAdminAppSettingsFromFirestore(defaultSub, defaultAds)
        } else {
            null
        }
        return AppConfigSyncResult(
            publicStatusResult = publicResult,
            adminSettingsResult = adminResult,
            isAdminSettingsAuthorized = isAuthorizedAdmin
        )
    }

    /**
     * Backward-compatible wrapper that reads `/app_config/public_status` (for all callers including Guests)
     * and `/app_config/admin_settings` (strictly for verified Admins/Owners only), never reading the
     * deprecated `/app_config/global_settings` document.
     */
    suspend fun fetchGlobalAppConfigFromFirestore(
        defaultSub: SubscriptionPlanConfig,
        defaultAds: AppAdsAndSettingsConfig
    ): Pair<SubscriptionPlanConfig, AppAdsAndSettingsConfig>? {
        val separated = fetchSeparatedAppConfigFromFirestore(defaultSub, defaultAds)
        val publicSnap = separated.publicStatusResult.getOrNull()
        val adminSnap = separated.adminSettingsResult?.getOrNull()
        if (separated.publicStatusResult.isFailure && (separated.adminSettingsResult == null || separated.adminSettingsResult.isFailure)) {
            return null
        }
        val cleanDefaultsAds = AppAdsAndSettingsConfig()
        val resolvedSub = if (separated.isAdminSettingsAuthorized && separated.adminSettingsResult?.isSuccess == true) {
            adminSnap?.subscriptionConfig ?: SubscriptionPlanConfig()
        } else {
            SubscriptionPlanConfig()
        }
        val baseAdsForRole = if (separated.isAdminSettingsAuthorized && separated.adminSettingsResult?.isSuccess == true) {
            if (adminSnap != null) {
                cleanDefaultsAds.copy(
                    adsEnabled = adminSnap.adsEnabled,
                    bannerAdsEnabled = adminSnap.bannerAdsEnabled,
                    preRollVideoAdsEnabled = adminSnap.preRollVideoAdsEnabled,
                    interstitialFrequencyEpisodes = adminSnap.interstitialFrequencyEpisodes,
                    adNetworkProviderLabel = adminSnap.adNetworkProviderLabel
                )
            } else {
                cleanDefaultsAds
            }
        } else {
            cleanDefaultsAds
        }
        val resolvedAds = if (separated.publicStatusResult.isSuccess) {
            if (publicSnap != null) {
                baseAdsForRole.copy(
                    maintenanceMode = publicSnap.maintenanceMode,
                    forceUpdateRequired = publicSnap.forceUpdateRequired,
                    minSupportedVersion = publicSnap.minSupportedVersion,
                    announcementBanner = publicSnap.announcementBanner
                )
            } else {
                baseAdsForRole
            }
        } else {
            baseAdsForRole.copy(
                maintenanceMode = defaultAds.maintenanceMode,
                forceUpdateRequired = defaultAds.forceUpdateRequired,
                minSupportedVersion = defaultAds.minSupportedVersion,
                announcementBanner = defaultAds.announcementBanner
            )
        }
        return resolvedSub to resolvedAds
    }

    /**
     * Evaluates whether a WatchProgress update should be written to Cloud Firestore right now:
     * - Never writes every 400ms during active playback.
     * - During continuous playback (`forceImmediate == false`), writes at most once every
     *   [CLOUD_WATCH_SYNC_INTERVAL_MS] (20s) AND only when the playback position has changed by at least
     *   [MIN_PERIODIC_POSITION_DELTA_MS] (2,500ms).
     * - On pause, page change, episode completion, or player/app exit (`forceImmediate == true`),
     *   writes immediately ONLY if the position changed by at least [MIN_FORCED_POSITION_DELTA_MS] (1,000ms)
     *   or has never been synced in this session — preventing duplicate writes when position has not changed.
     */
    fun shouldSyncWatchProgressToCloud(
        episodeId: String,
        positionMs: Int,
        forceImmediate: Boolean,
        nowWallClockMs: Long = System.currentTimeMillis()
    ): Boolean {
        val cleanEpId = episodeId.trim()
        if (cleanEpId.isEmpty()) return false
        val safePos = positionMs.coerceAtLeast(0)
        val lastPos = lastSyncedPositionMsByEpisode[cleanEpId]
        val lastWallMs = lastSyncedWallClockMsByEpisode[cleanEpId]

        if (lastPos == null || lastWallMs == null) {
            return true
        }

        val posDelta = kotlin.math.abs(safePos - lastPos)
        return if (forceImmediate) {
            posDelta >= MIN_FORCED_POSITION_DELTA_MS
        } else {
            val elapsedMs = nowWallClockMs - lastWallMs
            elapsedMs >= CLOUD_WATCH_SYNC_INTERVAL_MS && posDelta >= MIN_PERIODIC_POSITION_DELTA_MS
        }
    }

    /**
     * Throttled Cloud Firestore sync for WatchProgress:
     * Checks [shouldSyncWatchProgressToCloud] before issuing a Firestore network write.
     */
    suspend fun syncWatchProgressToFirestoreThrottled(
        progress: WatchProgress,
        durationMs: Long = 180_000L,
        forceImmediate: Boolean = false,
        nowWallClockMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (!shouldSyncWatchProgressToCloud(
                episodeId = progress.episodeId,
                positionMs = progress.lastPositionMs,
                forceImmediate = forceImmediate,
                nowWallClockMs = nowWallClockMs
            )
        ) {
            return false
        }
        return syncWatchProgressToFirestore(
            progress = progress,
            durationMs = durationMs,
            recordedWallClockMs = nowWallClockMs
        )
    }

    private fun isInMemoryUserSuspendedLocked(uid: String): Boolean {
        val doc = inMemoryManagedUsersDocs[uid.trim()] ?: return false
        val status = (doc["status"] as? String)?.trim()
        val isSuspended = (doc["isSuspended"] as? Boolean) ?: false
        return isSuspended || (status != null && status != "active")
    }

    /**
     * Saves user WatchProgress to Cloud Firestore under `users/{uid}/watch_history/{episodeId}`
     * when a real authenticated Firebase user session is active.
     */
    suspend fun syncWatchProgressToFirestore(
        progress: WatchProgress,
        durationMs: Long = 180_000L,
        recordedWallClockMs: Long = System.currentTimeMillis()
    ): Boolean {
        val uid = resolveActiveAuthUid() ?: return false
        val cleanEpId = progress.episodeId.trim()
        val cleanSeriesId = progress.seriesId.trim()
        if (cleanEpId.isEmpty() || cleanSeriesId.isEmpty()) return false
        val safeDurationMs = durationMs.coerceIn(1_000L, 86_400_000L)
        val safePos = progress.lastPositionMs.coerceAtLeast(0).coerceAtMost(safeDurationMs.toInt())
        val safeEpNumber = progress.episodeNumber.coerceIn(1, 50_000)
        val safeUpdatedAt = progress.timestampMillis.coerceAtLeast(0L)
        val payload = mapOf(
            "userId" to uid,
            "seriesId" to cleanSeriesId,
            "episodeId" to cleanEpId,
            "episodeNumber" to safeEpNumber,
            "positionMs" to safePos,
            "durationMs" to safeDurationMs,
            "updatedAtEpochMs" to safeUpdatedAt
        )

        if (isRobolectricWithoutEmulatorEnv) {
            return synchronized(inMemoryFirestoreLock) {
                if (isInMemoryUserSuspendedLocked(uid)) return@synchronized false
                val userMap = inMemoryUserWatchHistoryDocs.getOrPut(uid) { LinkedHashMap() }
                userMap[cleanEpId] = payload
                lastSyncedPositionMsByEpisode[cleanEpId] = safePos
                lastSyncedWallClockMsByEpisode[cleanEpId] = recordedWallClockMs
                cloudWatchSyncWritesCounter.incrementAndGet()
                true
            }
        }

        val db = firestoreOrNull ?: return false
        val docRef = db.collection("users")
            .document(uid)
            .collection("watch_history")
            .document(cleanEpId)
        val prevPos = lastSyncedPositionMsByEpisode.put(cleanEpId, safePos)
        val prevWall = lastSyncedWallClockMsByEpisode.put(cleanEpId, recordedWallClockMs)
        cloudWatchSyncWritesCounter.incrementAndGet()
        return try {
            docRef.set(payload).await()
            true
        } catch (e: CancellationException) {
            if (prevPos != null) lastSyncedPositionMsByEpisode[cleanEpId] = prevPos else lastSyncedPositionMsByEpisode.remove(cleanEpId)
            if (prevWall != null) lastSyncedWallClockMsByEpisode[cleanEpId] = prevWall else lastSyncedWallClockMsByEpisode.remove(cleanEpId)
            cloudWatchSyncWritesCounter.decrementAndGet()
            throw e
        } catch (e: Exception) {
            if (prevPos != null) lastSyncedPositionMsByEpisode[cleanEpId] = prevPos else lastSyncedPositionMsByEpisode.remove(cleanEpId)
            if (prevWall != null) lastSyncedWallClockMsByEpisode[cleanEpId] = prevWall else lastSyncedWallClockMsByEpisode.remove(cleanEpId)
            cloudWatchSyncWritesCounter.decrementAndGet()
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            false
        }
    }

    /**
     * Syncs a user's favorite series toggle to `/users/{uid}/favorites/{seriesId}` in strict compliance
     * with `isFavoritePayloadValid` in `firestore.rules` (exact 3 keys: `userId`, `seriesId`, `addedAtEpochMs`).
     */
    suspend fun syncUserFavoriteToFirestore(
        seriesId: String,
        isFavorited: Boolean
    ): Result<Boolean> {
        val uid = resolveActiveAuthUid()
            ?: return Result.failure(SecurityException("PERMISSION_DENIED: يجب تسجيل الدخول لحفظ المفضلة سحابياً"))
        val cleanSeriesId = seriesId.trim()
        if (cleanSeriesId.isEmpty() || cleanSeriesId.length > 120) {
            return Result.failure(IllegalArgumentException("معرف المسلسل (seriesId) غير صالح"))
        }
        val nowMs = (simulatedServerNowEpochMsOverride ?: System.currentTimeMillis()).coerceAtLeast(1L)
        val payload = mapOf(
            "userId" to uid,
            "seriesId" to cleanSeriesId,
            "addedAtEpochMs" to nowMs
        )

        if (isRobolectricWithoutEmulatorEnv) {
            val delayMs = simulatedFavoriteWriteDelayMsForTest
            if (delayMs > 0L) {
                kotlinx.coroutines.delay(delayMs)
            }
            return synchronized(inMemoryFirestoreLock) {
                simulatedFavoriteWriteFailureForTest?.let { return@synchronized Result.failure(it) }
                if (isInMemoryUserSuspendedLocked(uid)) {
                    return@synchronized Result.failure(SecurityException("PERMISSION_DENIED: الحساب موقوف"))
                }
                val userMap = inMemoryUserFavoritesDocs.getOrPut(uid) { LinkedHashMap() }
                if (isFavorited) {
                    userMap[cleanSeriesId] = payload
                } else {
                    userMap.remove(cleanSeriesId)
                }
                Result.success(isFavorited)
            }
        }

        val db = firestoreOrNull
            ?: return Result.failure(IllegalStateException("خدمة Firestore غير متاحة"))
        val docRef = db.collection("users")
            .document(uid)
            .collection("favorites")
            .document(cleanSeriesId)
        return try {
            if (isFavorited) {
                docRef.set(payload).await()
            } else {
                docRef.delete().await()
            }
            Result.success(isFavorited)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(
                e,
                if (isFavorited) OperationType.CREATE else OperationType.DELETE,
                docRef.path
            )
            Result.failure(e)
        }
    }

    private val REQUIRED_USER_LIKE_KEYS = setOf(
        "userId",
        "seriesId",
        "episodeId",
        "isLiked",
        "updatedAtEpochMs"
    )

    private val REQUIRED_EPISODE_STATS_KEYS = setOf(
        "episodeId",
        "seriesId",
        "likesCount",
        "updatedAtEpochMs"
    )

    data class EpisodeLikeTransitionOutcome(
        val seriesId: String,
        val episodeId: String,
        val isLiked: Boolean,
        val updatedLikesCount: Int,
        val updatedAtEpochMs: Long
    )

    /**
     * Validates a candidate `/users/{uid}/likes/{episodeId}` document against `firestore.rules`
     * (`match /users/{userId}/likes/{episodeId}` & `isVerifiedLikeTransition`).
     * - Strictly requires and allows ONLY: `['userId', 'seriesId', 'episodeId', 'isLiked', 'updatedAtEpochMs']`.
     * - Rejects forbidden fields such as `likeCount`.
     */
    fun validateUserLikeDocAgainstRules(
        expectedUserId: String,
        expectedSeriesId: String,
        expectedEpisodeId: String,
        data: Map<String, Any?>
    ): Result<Unit> {
        val cleanUid = expectedUserId.trim()
        val cleanSeriesId = expectedSeriesId.trim()
        val cleanEpisodeId = expectedEpisodeId.trim()
        if (cleanUid.isEmpty()) {
            return Result.failure(SecurityException("المستخدم غير مسجل الدخول"))
        }
        val missing = REQUIRED_USER_LIKE_KEYS.filter { it !in data || data[it] == null }
        if (missing.isNotEmpty()) {
            return Result.failure(IllegalArgumentException("وثيقة الإعجاب تفتقد حقولاً إلزامية: $missing"))
        }
        val extra = data.keys - REQUIRED_USER_LIKE_KEYS
        if (extra.isNotEmpty()) {
            return Result.failure(IllegalArgumentException("وثيقة الإعجاب تحتوي على حقول ممنوعة في القواعد: $extra"))
        }
        if (data["userId"] != cleanUid) {
            return Result.failure(IllegalArgumentException("حقل userId في وثيقة الإعجاب لا يطابق المستخدم المصادق"))
        }
        val seriesId = data["seriesId"] as? String
        if (seriesId.isNullOrEmpty() || seriesId.length > 120 || seriesId != cleanSeriesId) {
            return Result.failure(IllegalArgumentException("حقل seriesId في وثيقة الإعجاب غير صالح أو لا يطابق المسلسل"))
        }
        if (data["episodeId"] != cleanEpisodeId) {
            return Result.failure(IllegalArgumentException("حقل episodeId في وثيقة الإعجاب لا يطابق معرف الوثيقة"))
        }
        if (data["isLiked"] != true) {
            return Result.failure(IllegalArgumentException("حقل isLiked في وثيقة الإعجاب يجب أن يكون true"))
        }
        val updatedAt = readIntegralLongExact(data["updatedAtEpochMs"])
            ?: return Result.failure(IllegalArgumentException("حقل updatedAtEpochMs في وثيقة الإعجاب يجب أن يكون int"))
        if (updatedAt < 0L) {
            return Result.failure(IllegalArgumentException("حقل updatedAtEpochMs في وثيقة الإعجاب لا يمكن أن يكون سالباً"))
        }
        return Result.success(Unit)
    }

    /**
     * Validates a candidate `/episode_stats/{episodeId}` document against `firestore.rules`
     * (`match /episode_stats/{episodeId}`).
     * - Strictly requires and allows ONLY: `['episodeId', 'seriesId', 'likesCount', 'updatedAtEpochMs']`.
     */
    fun validateEpisodeStatsDocAgainstRules(
        expectedSeriesId: String,
        expectedEpisodeId: String,
        data: Map<String, Any?>
    ): Result<Unit> {
        val cleanSeriesId = expectedSeriesId.trim()
        val cleanEpisodeId = expectedEpisodeId.trim()
        val missing = REQUIRED_EPISODE_STATS_KEYS.filter { it !in data || data[it] == null }
        if (missing.isNotEmpty()) {
            return Result.failure(IllegalArgumentException("وثيقة episode_stats تفتقد حقولاً إلزامية: $missing"))
        }
        val extra = data.keys - REQUIRED_EPISODE_STATS_KEYS
        if (extra.isNotEmpty()) {
            return Result.failure(IllegalArgumentException("وثيقة episode_stats تحتوي على حقول غير مسموحة: $extra"))
        }
        if (data["episodeId"] != cleanEpisodeId) {
            return Result.failure(IllegalArgumentException("حقل episodeId في episode_stats لا يطابق معرف الحلقة"))
        }
        val seriesId = data["seriesId"] as? String
        if (seriesId.isNullOrEmpty() || seriesId.length > 120 || seriesId != cleanSeriesId) {
            return Result.failure(IllegalArgumentException("حقل seriesId في episode_stats غير صالح أو متعارض"))
        }
        val likesCount = readIntegralLongExact(data["likesCount"])
            ?: return Result.failure(IllegalArgumentException("حقل likesCount في episode_stats يجب أن يكون int"))
        if (likesCount < 0L) {
            return Result.failure(IllegalArgumentException("حقل likesCount في episode_stats لا يمكن أن يكون سالباً"))
        }
        val updatedAt = readIntegralLongExact(data["updatedAtEpochMs"])
            ?: return Result.failure(IllegalArgumentException("حقل updatedAtEpochMs في episode_stats يجب أن يكون int"))
        if (updatedAt < 0L) {
            return Result.failure(IllegalArgumentException("حقل updatedAtEpochMs في episode_stats يجب أن يكون >= 0"))
        }
        return Result.success(Unit)
    }

    /**
     * Executes an atomic bidirectional episode Like (`targetLiked == true`) or Unlike (`targetLiked == false`)
     * coupling `/users/{uid}/likes/{episodeId}` and `/episode_stats/{episodeId}` in strict compliance with
     * `isVerifiedLikeTransition`, `isVerifiedUnlikeTransition`, `isCoupledStatsIncrementAfter`, and
     * `isCoupledStatsDecrementAfter` in `firestore.rules`.
     *
     * Rules & invariants enforced:
     * 1. Caller must be signed in (`request.auth.uid != null`, never Guest/`local_device`) and not suspended.
     * 2. Both `/series/{seriesId}` (`isPublishedSeries`) and `/series/{seriesId}/episodes/{episodeId}`
     *    (`isPublishedEpisode`) must exist and be published (`isSeriesAndEpisodePublishedInDb`).
     * 3. For Like (`targetLiked == true`):
     *    - Rejects duplicate like if `/users/{uid}/likes/{episodeId}` already exists (`beforeLike == null`).
     *    - Creates `/users/{uid}/likes/{episodeId}` with exact 5 keys (`userId`, `seriesId`, `episodeId`, `isLiked=true`, `updatedAtEpochMs`).
     *    - If `/episode_stats/{episodeId}` does not exist, creates it with `likesCount = 1`; if it exists, verifies
     *      `beforeStats.seriesId == seriesId` and updates `likesCount = beforeStats.likesCount + 1`.
     * 4. For Unlike (`targetLiked == false`):
     *    - Rejects unliking if `/users/{uid}/likes/{episodeId}` does not exist (`beforeLike != null`).
     *    - Verifies `beforeStats != null`, `beforeStats.seriesId == seriesId`, and `beforeStats.likesCount >= 1`.
     *    - Deletes `/users/{uid}/likes/{episodeId}` and updates `/episode_stats/{episodeId}` with `likesCount = beforeStats.likesCount - 1`.
     * 5. Atomicity: neither document is mutated if the other fails validation or write.
     */
    suspend fun executeAtomicEpisodeLikeTransitionInFirestore(
        seriesId: String,
        episodeId: String,
        targetLiked: Boolean
    ): Result<EpisodeLikeTransitionOutcome> {
        val uid = resolveActiveAuthUid()
        if (uid.isNullOrBlank() || uid == "local_device") {
            return Result.failure(
                SecurityException("رفض الوصول: يجب تسجيل الدخول بحساب موثق للإعجاب بالحلقات (وضع الضيف غير مصرح بالكتابة)")
            )
        }
        val cleanSeriesId = seriesId.trim()
        val cleanEpisodeId = episodeId.trim()
        if (cleanSeriesId.isEmpty() || cleanSeriesId.length > 120) {
            return Result.failure(IllegalArgumentException("معرف المسلسل (seriesId) غير صالح"))
        }
        if (cleanEpisodeId.isEmpty() || cleanEpisodeId.length > 128) {
            return Result.failure(IllegalArgumentException("معرف الحلقة (episodeId) غير صالح"))
        }

        val delayMs = simulatedLikeOperationDelayMsForTest
        if (delayMs > 0L) {
            kotlinx.coroutines.delay(delayMs)
        }

        val nowMs = (simulatedServerNowEpochMsOverride ?: System.currentTimeMillis()).coerceAtLeast(1L)
        val estimatedServerNowMs = resolveEstimatedServerNowMs()

        if (isRobolectricWithoutEmulatorEnv) {
            return synchronized(inMemoryFirestoreLock) {
                val managedUserDoc = inMemoryManagedUsersDocs[uid]
                if ((managedUserDoc?.get("isSuspended") as? Boolean) == true) {
                    return@synchronized Result.failure(
                        SecurityException("رفض الوصول: الحساب موقوف (isSuspended == true)")
                    )
                }

                val seriesDoc = inMemorySeriesDocs[cleanSeriesId]
                    ?: return@synchronized Result.failure(
                        IllegalStateException("المسلسل ($cleanSeriesId) غير موجود في Firestore")
                    )
                val isSeriesPub = (seriesDoc["publicCatalogEligible"] as? Boolean) == true &&
                    (seriesDoc["isPublished"] as? Boolean) == true &&
                    (seriesDoc["publicationStatus"] as? String)?.trim() == "published" &&
                    (readIntegralLongExact(seriesDoc["publishedEpisodesCount"]) ?: 0L) >= 1L &&
                    (readIntegralLongExact(seriesDoc["publishedToAudienceEpisodesCount"]) ?: -1L) ==
                        (readIntegralLongExact(seriesDoc["publishedEpisodesCount"]) ?: 0L) &&
                    (readIntegralLongExact(seriesDoc["rightsExpireAtEpochMs"]) ?: 0L) > estimatedServerNowMs
                if (!isSeriesPub) {
                    return@synchronized Result.failure(
                        IllegalStateException("رفض الإعجاب: المسلسل ($cleanSeriesId) غير منشور أو انتهت صلاحية حقوقه")
                    )
                }

                val epDoc = inMemoryEpisodeDocs[cleanSeriesId]?.get(cleanEpisodeId)
                    ?: return@synchronized Result.failure(
                        IllegalStateException("الحلقة ($cleanEpisodeId) غير موجودة تحت المسلسل ($cleanSeriesId)")
                    )
                val isEpPub = (epDoc["isPublished"] as? Boolean) == true &&
                    (epDoc["seriesIsPublished"] as? Boolean) == true
                if (!isEpPub) {
                    return@synchronized Result.failure(
                        IllegalStateException("رفض الإعجاب: الحلقة ($cleanEpisodeId) غير منشورة للجمهور")
                    )
                }

                val userLikesMap = inMemoryUserLikesDocs.getOrPut(uid) { LinkedHashMap() }
                val beforeLike = userLikesMap[cleanEpisodeId]
                val beforeStats = inMemoryEpisodeStatsDocs[cleanEpisodeId]

                if (targetLiked) {
                    if (beforeLike != null) {
                        return@synchronized Result.failure(
                            IllegalStateException("رفض الإعجاب المكرر: الحلقة ($cleanEpisodeId) معجب بها مسبقاً للمستخدم ($uid)")
                        )
                    }
                    val newLikesCountLong = if (beforeStats == null) {
                        1L
                    } else {
                        val existingStatsSeriesId = (beforeStats["seriesId"] as? String)?.trim()
                        if (existingStatsSeriesId != cleanSeriesId) {
                            return@synchronized Result.failure(
                                IllegalStateException("تعارض seriesId في episode_stats/$cleanEpisodeId ($existingStatsSeriesId != $cleanSeriesId)")
                            )
                        }
                        val prevCount = readIntegralLongExact(beforeStats["likesCount"])
                            ?: return@synchronized Result.failure(
                                IllegalStateException("قيمة likesCount الحالية في episode_stats/$cleanEpisodeId غير صالحة")
                            )
                        if (prevCount < 0L) {
                            return@synchronized Result.failure(
                                IllegalStateException("قيمة likesCount الحالية في episode_stats/$cleanEpisodeId سالبة")
                            )
                        }
                        prevCount + 1L
                    }

                    val candidateLikeDoc = LinkedHashMap<String, Any>().apply {
                        put("userId", uid)
                        put("seriesId", cleanSeriesId)
                        put("episodeId", cleanEpisodeId)
                        put("isLiked", true)
                        put("updatedAtEpochMs", nowMs)
                    }
                    val candidateStatsDoc = LinkedHashMap<String, Any>().apply {
                        put("episodeId", cleanEpisodeId)
                        put("seriesId", cleanSeriesId)
                        put("likesCount", newLikesCountLong)
                        put("updatedAtEpochMs", nowMs)
                    }

                    validateUserLikeDocAgainstRules(uid, cleanSeriesId, cleanEpisodeId, candidateLikeDoc).getOrElse {
                        return@synchronized Result.failure(it)
                    }
                    validateEpisodeStatsDocAgainstRules(cleanSeriesId, cleanEpisodeId, candidateStatsDoc).getOrElse {
                        return@synchronized Result.failure(it)
                    }

                    // Check simulated failures BEFORE committing any state so transaction rollback is 100% atomic
                    simulatedLikeDocWriteFailureForTest?.let { return@synchronized Result.failure(it) }
                    simulatedEpisodeStatsWriteFailureForTest?.let { return@synchronized Result.failure(it) }

                    // Atomic commit of both documents
                    userLikesMap[cleanEpisodeId] = candidateLikeDoc
                    inMemoryEpisodeStatsDocs[cleanEpisodeId] = candidateStatsDoc
                    Result.success(
                        EpisodeLikeTransitionOutcome(
                            seriesId = cleanSeriesId,
                            episodeId = cleanEpisodeId,
                            isLiked = true,
                            updatedLikesCount = newLikesCountLong.toInt(),
                            updatedAtEpochMs = nowMs
                        )
                    )
                } else {
                    if (beforeLike == null) {
                        return@synchronized Result.failure(
                            IllegalStateException("رفض إزالة الإعجاب: لا توجد وثيقة إعجاب حالية للحلقة ($cleanEpisodeId)")
                        )
                    }
                    val beforeLikeUid = (beforeLike["userId"] as? String)?.trim()
                    val beforeLikeSeriesId = (beforeLike["seriesId"] as? String)?.trim()
                    val beforeLikeEpId = (beforeLike["episodeId"] as? String)?.trim()
                    val beforeLikeFlag = beforeLike["isLiked"] as? Boolean
                    if (beforeLikeUid != uid || beforeLikeSeriesId != cleanSeriesId || beforeLikeEpId != cleanEpisodeId || beforeLikeFlag != true) {
                        return@synchronized Result.failure(
                            IllegalStateException("وثيقة الإعجاب الحالية للحلقة ($cleanEpisodeId) غير متطابقة مع شروط isVerifiedUnlikeTransition")
                        )
                    }
                    if (beforeStats == null) {
                        return@synchronized Result.failure(
                            IllegalStateException("رفض إزالة الإعجاب: وثيقة episode_stats/$cleanEpisodeId غير موجودة")
                        )
                    }
                    val statsSeriesId = (beforeStats["seriesId"] as? String)?.trim()
                    if (statsSeriesId != cleanSeriesId) {
                        return@synchronized Result.failure(
                            IllegalStateException("تعارض seriesId في episode_stats/$cleanEpisodeId ($statsSeriesId != $cleanSeriesId)")
                        )
                    }
                    val prevCount = readIntegralLongExact(beforeStats["likesCount"])
                        ?: return@synchronized Result.failure(
                            IllegalStateException("قيمة likesCount الحالية في episode_stats/$cleanEpisodeId غير صالحة")
                        )
                    val newLikesCountLong = prevCount - 1L
                    if (newLikesCountLong < 0L) {
                        return@synchronized Result.failure(
                            IllegalStateException("رفض إزالة الإعجاب: لا يمكن أن يصبح عداد الإعجابات سالباً")
                        )
                    }

                    val candidateStatsDoc = LinkedHashMap<String, Any>().apply {
                        put("episodeId", cleanEpisodeId)
                        put("seriesId", cleanSeriesId)
                        put("likesCount", newLikesCountLong)
                        put("updatedAtEpochMs", nowMs)
                    }
                    validateEpisodeStatsDocAgainstRules(cleanSeriesId, cleanEpisodeId, candidateStatsDoc).getOrElse {
                        return@synchronized Result.failure(it)
                    }

                    // Check simulated failures BEFORE committing any state so transaction rollback is 100% atomic
                    simulatedLikeDocWriteFailureForTest?.let { return@synchronized Result.failure(it) }
                    simulatedEpisodeStatsWriteFailureForTest?.let { return@synchronized Result.failure(it) }

                    // Atomic commit: delete like doc and decrement episode_stats
                    userLikesMap.remove(cleanEpisodeId)
                    inMemoryEpisodeStatsDocs[cleanEpisodeId] = candidateStatsDoc
                    Result.success(
                        EpisodeLikeTransitionOutcome(
                            seriesId = cleanSeriesId,
                            episodeId = cleanEpisodeId,
                            isLiked = false,
                            updatedLikesCount = newLikesCountLong.toInt(),
                            updatedAtEpochMs = nowMs
                        )
                    )
                }
            }
        }

        val db = firestoreOrNull
            ?: return Result.failure(IllegalStateException("Cloud Firestore غير مهيأ"))
        val seriesDocRef = db.collection("series").document(cleanSeriesId)
        val epDocRef = seriesDocRef.collection("episodes").document(cleanEpisodeId)
        val likeDocRef = db.collection("users").document(uid).collection("likes").document(cleanEpisodeId)
        val statsDocRef = db.collection("episode_stats").document(cleanEpisodeId)
        val managedUserRef = db.collection("managed_users").document(uid)

        return try {
            val outcome = db.runTransaction { transaction ->
                val managedSnap = transaction.get(managedUserRef)
                if (managedSnap.exists() && managedSnap.getBoolean("isSuspended") == true) {
                    throw SecurityException("رفض الوصول: الحساب موقوف (isSuspended == true)")
                }

                val seriesSnap = transaction.get(seriesDocRef)
                if (!seriesSnap.exists()) {
                    throw IllegalStateException("المسلسل ($cleanSeriesId) غير موجود في Firestore")
                }
                val sData = seriesSnap.data.orEmpty()
                val isSeriesPub = (sData["publicCatalogEligible"] as? Boolean) == true &&
                    (sData["isPublished"] as? Boolean) == true &&
                    (sData["publicationStatus"] as? String)?.trim() == "published" &&
                    (readIntegralLongExact(sData["publishedEpisodesCount"]) ?: 0L) >= 1L &&
                    (readIntegralLongExact(sData["publishedToAudienceEpisodesCount"]) ?: -1L) ==
                        (readIntegralLongExact(sData["publishedEpisodesCount"]) ?: 0L) &&
                    (readIntegralLongExact(sData["rightsExpireAtEpochMs"]) ?: 0L) > estimatedServerNowMs
                if (!isSeriesPub) {
                    throw IllegalStateException("رفض الإعجاب: المسلسل ($cleanSeriesId) غير منشور أو انتهت صلاحية حقوقه")
                }

                val epSnap = transaction.get(epDocRef)
                if (!epSnap.exists()) {
                    throw IllegalStateException("الحلقة ($cleanEpisodeId) غير موجودة تحت المسلسل ($cleanSeriesId)")
                }
                val isEpPub = epSnap.getBoolean("isPublished") == true &&
                    epSnap.getBoolean("seriesIsPublished") == true
                if (!isEpPub) {
                    throw IllegalStateException("رفض الإعجاب: الحلقة ($cleanEpisodeId) غير منشورة للجمهور")
                }

                val beforeLikeSnap = transaction.get(likeDocRef)
                val beforeStatsSnap = transaction.get(statsDocRef)

                if (targetLiked) {
                    if (beforeLikeSnap.exists()) {
                        throw IllegalStateException("رفض الإعجاب المكرر: الحلقة ($cleanEpisodeId) معجب بها مسبقاً")
                    }
                    val newLikesCountLong = if (!beforeStatsSnap.exists()) {
                        1L
                    } else {
                        val existingStatsSeriesId = beforeStatsSnap.getString("seriesId")?.trim()
                        if (existingStatsSeriesId != cleanSeriesId) {
                            throw IllegalStateException("تعارض seriesId في episode_stats/$cleanEpisodeId ($existingStatsSeriesId != $cleanSeriesId)")
                        }
                        val prevCount = readIntegralLongExact(beforeStatsSnap.data?.get("likesCount"))
                            ?: throw IllegalStateException("قيمة likesCount الحالية في episode_stats/$cleanEpisodeId غير صالحة")
                        if (prevCount < 0L) {
                            throw IllegalStateException("قيمة likesCount الحالية في episode_stats/$cleanEpisodeId سالبة")
                        }
                        prevCount + 1L
                    }

                    val candidateLikeDoc = mapOf<String, Any>(
                        "userId" to uid,
                        "seriesId" to cleanSeriesId,
                        "episodeId" to cleanEpisodeId,
                        "isLiked" to true,
                        "updatedAtEpochMs" to nowMs
                    )
                    val candidateStatsDoc = mapOf<String, Any>(
                        "episodeId" to cleanEpisodeId,
                        "seriesId" to cleanSeriesId,
                        "likesCount" to newLikesCountLong,
                        "updatedAtEpochMs" to nowMs
                    )

                    validateUserLikeDocAgainstRules(uid, cleanSeriesId, cleanEpisodeId, candidateLikeDoc).getOrThrow()
                    validateEpisodeStatsDocAgainstRules(cleanSeriesId, cleanEpisodeId, candidateStatsDoc).getOrThrow()

                    simulatedLikeDocWriteFailureForTest?.let { throw it }
                    simulatedEpisodeStatsWriteFailureForTest?.let { throw it }

                    transaction.set(likeDocRef, candidateLikeDoc)
                    transaction.set(statsDocRef, candidateStatsDoc)
                    EpisodeLikeTransitionOutcome(
                        seriesId = cleanSeriesId,
                        episodeId = cleanEpisodeId,
                        isLiked = true,
                        updatedLikesCount = newLikesCountLong.toInt(),
                        updatedAtEpochMs = nowMs
                    )
                } else {
                    if (!beforeLikeSnap.exists()) {
                        throw IllegalStateException("رفض إزالة الإعجاب: لا توجد وثيقة إعجاب حالية للحلقة ($cleanEpisodeId)")
                    }
                    val beforeLikeData = beforeLikeSnap.data.orEmpty()
                    val beforeLikeUid = (beforeLikeData["userId"] as? String)?.trim()
                    val beforeLikeSeriesId = (beforeLikeData["seriesId"] as? String)?.trim()
                    val beforeLikeEpId = (beforeLikeData["episodeId"] as? String)?.trim()
                    val beforeLikeFlag = beforeLikeData["isLiked"] as? Boolean
                    if (beforeLikeUid != uid || beforeLikeSeriesId != cleanSeriesId || beforeLikeEpId != cleanEpisodeId || beforeLikeFlag != true) {
                        throw IllegalStateException("وثيقة الإعجاب الحالية للحلقة ($cleanEpisodeId) غير متطابقة مع شروط isVerifiedUnlikeTransition")
                    }
                    if (!beforeStatsSnap.exists()) {
                        throw IllegalStateException("رفض إزالة الإعجاب: وثيقة episode_stats/$cleanEpisodeId غير موجودة")
                    }
                    val statsSeriesId = beforeStatsSnap.getString("seriesId")?.trim()
                    if (statsSeriesId != cleanSeriesId) {
                        throw IllegalStateException("تعارض seriesId في episode_stats/$cleanEpisodeId ($statsSeriesId != $cleanSeriesId)")
                    }
                    val prevCount = readIntegralLongExact(beforeStatsSnap.data?.get("likesCount"))
                        ?: throw IllegalStateException("قيمة likesCount الحالية في episode_stats/$cleanEpisodeId غير صالحة")
                    val newLikesCountLong = prevCount - 1L
                    if (newLikesCountLong < 0L) {
                        throw IllegalStateException("رفض إزالة الإعجاب: لا يمكن أن يصبح عداد الإعجابات سالباً")
                    }

                    val candidateStatsDoc = mapOf<String, Any>(
                        "episodeId" to cleanEpisodeId,
                        "seriesId" to cleanSeriesId,
                        "likesCount" to newLikesCountLong,
                        "updatedAtEpochMs" to nowMs
                    )
                    validateEpisodeStatsDocAgainstRules(cleanSeriesId, cleanEpisodeId, candidateStatsDoc).getOrThrow()

                    simulatedLikeDocWriteFailureForTest?.let { throw it }
                    simulatedEpisodeStatsWriteFailureForTest?.let { throw it }

                    transaction.delete(likeDocRef)
                    transaction.set(statsDocRef, candidateStatsDoc)
                    EpisodeLikeTransitionOutcome(
                        seriesId = cleanSeriesId,
                        episodeId = cleanEpisodeId,
                        isLiked = false,
                        updatedLikesCount = newLikesCountLong.toInt(),
                        updatedAtEpochMs = nowMs
                    )
                }
            }.await()
            Result.success(outcome)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(
                e,
                if (targetLiked) OperationType.CREATE else OperationType.DELETE,
                likeDocRef.path
            )
            Result.failure(e)
        }
    }

    /**
     * Resolves `seriesId` for an `episodeId` from in-memory or Firestore state when a legacy caller
     * does not explicitly provide `seriesId`.
     */
    private suspend fun resolveSeriesIdForEpisode(episodeId: String): String? {
        val cleanEpId = episodeId.trim()
        if (cleanEpId.isEmpty()) return null
        val fromAdminCatalog = getAdminSeriesCatalog()
            .firstOrNull { s -> s.episodes.any { it.id == cleanEpId } }
            ?.id
            ?.trim()
        if (!fromAdminCatalog.isNullOrEmpty()) return fromAdminCatalog
        if (isRobolectricWithoutEmulatorEnv) {
            synchronized(inMemoryFirestoreLock) {
                val fromStats = (inMemoryEpisodeStatsDocs[cleanEpId]?.get("seriesId") as? String)?.trim()
                if (!fromStats.isNullOrEmpty()) return fromStats
                for ((sId, epMap) in inMemoryEpisodeDocs) {
                    if (epMap.containsKey(cleanEpId)) return sId
                }
                val uid = resolveActiveAuthUid()
                if (!uid.isNullOrEmpty()) {
                    val fromUserLike = (inMemoryUserLikesDocs[uid]?.get(cleanEpId)?.get("seriesId") as? String)?.trim()
                    if (!fromUserLike.isNullOrEmpty()) return fromUserLike
                }
            }
        }
        val db = firestoreOrNull
        if (db != null && !isRobolectricWithoutEmulatorEnv) {
            val statsSnap = runCatching { db.collection("episode_stats").document(cleanEpId).get().await() }.getOrNull()
            val statsSeriesId = statsSnap?.getString("seriesId")?.trim()
            if (!statsSeriesId.isNullOrEmpty()) return statsSeriesId
            val uid = resolveActiveAuthUid()
            if (!uid.isNullOrEmpty()) {
                val likeSnap = runCatching {
                    db.collection("users").document(uid).collection("likes").document(cleanEpId).get().await()
                }.getOrNull()
                val likeSeriesId = likeSnap?.getString("seriesId")?.trim()
                if (!likeSeriesId.isNullOrEmpty()) return likeSeriesId
                val historySnap = runCatching {
                    db.collection("users").document(uid).collection("watch_history").document(cleanEpId).get().await()
                }.getOrNull()
                val historySeriesId = historySnap?.getString("seriesId")?.trim()
                if (!historySeriesId.isNullOrEmpty()) return historySeriesId
            }
        }
        return null
    }

    /**
     * Syncs an episode like toggle atomically to Cloud Firestore under `/users/{uid}/likes/{episodeId}`
     * and `/episode_stats/{episodeId}`. Never writes forbidden fields such as `likeCount` onto the user like document.
     */
    suspend fun syncEpisodeLikeToFirestore(
        episodeId: String,
        isLiked: Boolean,
        likeCount: Int = 0,
        seriesId: String = ""
    ): Boolean {
        val cleanEpId = episodeId.trim()
        val resolvedSeriesId = seriesId.trim().ifEmpty {
            resolveSeriesIdForEpisode(cleanEpId).orEmpty()
        }
        if (resolvedSeriesId.isEmpty()) {
            return false
        }
        return executeAtomicEpisodeLikeTransitionInFirestore(
            seriesId = resolvedSeriesId,
            episodeId = cleanEpId,
            targetLiked = isLiked
        ).isSuccess
    }

    private val REQUIRED_EPISODE_COMMENT_KEYS = setOf(
        "id",
        "seriesId",
        "episodeId",
        "userId",
        "authorName",
        "message",
        "timestampLabel",
        "createdAtEpochMs"
    )

    /**
     * Validates a candidate `/series/{seriesId}/episodes/{episodeId}/comments/{commentId}` document
     * against `firestore.rules` (`match /comments/{commentId}`):
     * - Strictly requires and allows ONLY the 8 approved keys (`hasAll` + `hasOnly`):
     *   `['id', 'seriesId', 'episodeId', 'userId', 'authorName', 'message', 'timestampLabel', 'createdAtEpochMs']`.
     * - Forbids `authorBadge` or any extra fields.
     * - Enforces exact identity and path parity: `id == commentId`, `seriesId == expectedSeriesId`,
     *   `episodeId == expectedEpisodeId`, `userId == expectedUserId`.
     * - Enforces string lengths: `authorName` in 1..80, `message` in 1..500, `timestampLabel` in 1..40.
     * - Enforces `createdAtEpochMs is int && createdAtEpochMs >= 0`.
     */
    fun validateEpisodeCommentDocAgainstRules(
        expectedSeriesId: String,
        expectedEpisodeId: String,
        expectedCommentId: String,
        expectedUserId: String?,
        data: Map<String, Any?>
    ): Result<Unit> {
        val cleanSeriesId = expectedSeriesId.trim()
        val cleanEpisodeId = expectedEpisodeId.trim()
        val cleanCommentId = expectedCommentId.trim()
        if (cleanSeriesId.isEmpty() || cleanSeriesId.length > 128) {
            return Result.failure(IllegalArgumentException("معرف المسلسل (seriesId) في التعليق غير صالح"))
        }
        if (cleanEpisodeId.isEmpty() || cleanEpisodeId.length > 128) {
            return Result.failure(IllegalArgumentException("معرف الحلقة (episodeId) في التعليق غير صالح"))
        }
        if (cleanCommentId.isEmpty() || cleanCommentId.length > 128) {
            return Result.failure(IllegalArgumentException("معرف التعليق (commentId) غير صالح"))
        }
        val missing = REQUIRED_EPISODE_COMMENT_KEYS.filter { it !in data || data[it] == null }
        if (missing.isNotEmpty()) {
            return Result.failure(IllegalArgumentException("وثيقة التعليق تفتقد حقولاً إلزامية: $missing"))
        }
        val extra = data.keys - REQUIRED_EPISODE_COMMENT_KEYS
        if (extra.isNotEmpty()) {
            return Result.failure(IllegalArgumentException("وثيقة التعليق تحتوي على حقول غير مسموحة في القواعد: $extra"))
        }
        val docId = data["id"] as? String
        if (docId.isNullOrEmpty() || docId != cleanCommentId) {
            return Result.failure(IllegalArgumentException("حقل id في وثيقة التعليق لا يطابق معرف الوثيقة"))
        }
        val docSeriesId = data["seriesId"] as? String
        if (docSeriesId.isNullOrEmpty() || docSeriesId != cleanSeriesId) {
            return Result.failure(IllegalArgumentException("حقل seriesId في وثيقة التعليق لا يطابق مسار المسلسل"))
        }
        val docEpisodeId = data["episodeId"] as? String
        if (docEpisodeId.isNullOrEmpty() || docEpisodeId != cleanEpisodeId) {
            return Result.failure(IllegalArgumentException("حقل episodeId في وثيقة التعليق لا يطابق مسار الحلقة"))
        }
        val docUserId = data["userId"] as? String
        if (docUserId.isNullOrBlank() || docUserId == "local_device") {
            return Result.failure(SecurityException("حقل userId في وثيقة التعليق غير صالح أو يشير إلى جلسة ضيف"))
        }
        if (expectedUserId != null && docUserId != expectedUserId.trim()) {
            return Result.failure(SecurityException("رفض أمني: حقل userId في التعليق لا يطابق UID المستخدم الحالي (منع انتحال الهوية)"))
        }
        val authorName = data["authorName"] as? String
        if (authorName == null || authorName.length !in 1..80) {
            return Result.failure(IllegalArgumentException("حقل authorName يجب أن يكون نصاً بطول من 1 إلى 80 حرفاً"))
        }
        val message = data["message"] as? String
        if (message == null || message.trim().isEmpty() || message.length !in 1..500) {
            return Result.failure(IllegalArgumentException("حقل message يجب أن يكون نصاً غير فارغ بطول من 1 إلى 500 حرف"))
        }
        val timestampLabel = data["timestampLabel"] as? String
        if (timestampLabel == null || timestampLabel.length !in 1..40) {
            return Result.failure(IllegalArgumentException("حقل timestampLabel يجب أن يكون نصاً بطول من 1 إلى 40 حرفاً"))
        }
        val createdAt = readIntegralLongExact(data["createdAtEpochMs"])
            ?: return Result.failure(IllegalArgumentException("حقل createdAtEpochMs في وثيقة التعليق يجب أن يكون int"))
        if (createdAt < 0L) {
            return Result.failure(IllegalArgumentException("حقل createdAtEpochMs في وثيقة التعليق يجب أن يكون >= 0"))
        }
        return Result.success(Unit)
    }

    private fun isCallerModeratorOrAdminInMemory(uid: String?): Boolean {
        val cleanUid = uid?.trim()?.takeIf { it.isNotEmpty() && it != "local_device" } ?: return false
        val adminDoc = inMemoryAdminDocs[cleanUid]
        if (adminDoc != null) {
            val enabled = (adminDoc["enabled"] as? Boolean) == true
            val role = AdminRole.fromFirestoreValue(adminDoc["role"]?.toString())
            if (enabled && role.canModerateComments) return true
        }
        val cached = getCachedAdminVerification()
        return cached.uid == cleanUid && cached.role.canModerateComments &&
            (cached.isVerifiedAdmin || cached.role == AdminRole.MODERATOR)
    }

    /**
     * Creates a user comment document in Cloud Firestore exclusively under:
     * `/series/{seriesId}/episodes/{episodeId}/comments/{commentId}`
     *
     * Strictly enforces:
     * 1. Active authenticated user (`uid != null && uid != "local_device"`).
     * 2. Identity match: `comment.userId` must match the authenticated caller's UID (blocks spoofing).
     * 3. Account status: caller must not be suspended (`isNotSuspended()`).
     * 4. Valid `seriesId`, `episodeId`, `comment.id`, and string lengths (`authorName` 1..80,
     *    `message` 1..500, `timestampLabel` 1..40).
     * 5. Parent series and episode must be published and series rights must not be expired
     *    (`isSeriesAndEpisodePublishedInDb(seriesId, episodeId)`).
     * 6. Payload contains ONLY the 8 approved keys (never sends `authorBadge` or extra fields).
     * 7. Rejects updates/overwrites if `commentId` already exists (`allow update: if false`).
     */
    suspend fun createEpisodeCommentInFirestore(comment: ReelComment): Result<ReelComment> {
        val activeUid = resolveActiveAuthUid()
        if (activeUid.isNullOrBlank() || activeUid == "local_device") {
            return Result.failure(
                SecurityException("رفض الوصول: يجب تسجيل الدخول بحساب موثق لإضافة تعليق (وضع الضيف غير مصرح بالكتابة)")
            )
        }

        val cleanCommentId = comment.id.trim()
        val cleanSeriesId = comment.seriesId.trim()
        val cleanEpisodeId = comment.episodeId.trim()
        val providedUserId = comment.userId.trim()

        if (cleanCommentId.isEmpty() || cleanCommentId.length > 128) {
            return Result.failure(IllegalArgumentException("معرف التعليق (id) غير صالح أو مفقود"))
        }
        if (cleanSeriesId.isEmpty() || cleanSeriesId.length > 128) {
            return Result.failure(IllegalArgumentException("معرف المسلسل (seriesId) مطلوب وغير صالح"))
        }
        if (cleanEpisodeId.isEmpty() || cleanEpisodeId.length > 128) {
            return Result.failure(IllegalArgumentException("معرف الحلقة (episodeId) مطلوب وغير صالح"))
        }
        if (providedUserId.isEmpty()) {
            return Result.failure(IllegalArgumentException("معرف المستخدم (userId) مطلوب في نموذج التعليق"))
        }
        if (providedUserId != activeUid) {
            return Result.failure(
                SecurityException("رفض أمني: userId في التعليق ($providedUserId) لا يطابق المستخدم المسجل ($activeUid)")
            )
        }

        val cleanAuthorName = comment.authorName.trim()
        if (cleanAuthorName.isEmpty() || cleanAuthorName.length > 80) {
            return Result.failure(IllegalArgumentException("اسم الكاتب (authorName) يجب أن يكون بين 1 و 80 حرفاً"))
        }

        val cleanMessage = comment.text.trim()
        if (cleanMessage.isEmpty() || cleanMessage.length > 500) {
            return Result.failure(IllegalArgumentException("نص التعليق (message) يجب أن يكون غير فارغ وبحد أقصى 500 حرف"))
        }

        val cleanTimestampLabel = comment.timeAgoLabel.trim()
        if (cleanTimestampLabel.isEmpty() || cleanTimestampLabel.length > 40) {
            return Result.failure(IllegalArgumentException("وسم الوقت (timestampLabel) يجب أن يكون بين 1 و 40 حرفاً"))
        }

        if (comment.createdAtEpochMs < 0L) {
            return Result.failure(IllegalArgumentException("وقت إنشاء التعليق (createdAtEpochMs) لا يمكن أن يكون سالباً"))
        }
        val effectiveCreatedAtMs = if (comment.createdAtEpochMs > 0L) {
            comment.createdAtEpochMs
        } else {
            (simulatedServerNowEpochMsOverride ?: System.currentTimeMillis()).coerceAtLeast(1L)
        }

        val delayMs = simulatedCommentOperationDelayMsForTest
        if (delayMs > 0L) {
            kotlinx.coroutines.delay(delayMs)
        }

        val payload = LinkedHashMap<String, Any>().apply {
            put("id", cleanCommentId)
            put("seriesId", cleanSeriesId)
            put("episodeId", cleanEpisodeId)
            put("userId", activeUid)
            put("authorName", cleanAuthorName)
            put("message", cleanMessage)
            put("timestampLabel", cleanTimestampLabel)
            put("createdAtEpochMs", effectiveCreatedAtMs)
        }

        validateEpisodeCommentDocAgainstRules(
            expectedSeriesId = cleanSeriesId,
            expectedEpisodeId = cleanEpisodeId,
            expectedCommentId = cleanCommentId,
            expectedUserId = activeUid,
            data = payload
        ).getOrElse {
            return Result.failure(it)
        }

        val estimatedServerNowMs = resolveEstimatedServerNowMs()
        val verifiedComment = comment.copy(
            id = cleanCommentId,
            seriesId = cleanSeriesId,
            episodeId = cleanEpisodeId,
            userId = activeUid,
            authorName = cleanAuthorName,
            text = cleanMessage,
            timeAgoLabel = cleanTimestampLabel,
            createdAtEpochMs = effectiveCreatedAtMs
        )

        if (isRobolectricWithoutEmulatorEnv) {
            return synchronized(inMemoryFirestoreLock) {
                val managedUserDoc = inMemoryManagedUsersDocs[activeUid]
                if ((managedUserDoc?.get("isSuspended") as? Boolean) == true) {
                    return@synchronized Result.failure(
                        SecurityException("رفض الوصول: الحساب موقوف (isSuspended == true) ولا يمكنه نشر تعليقات")
                    )
                }

                val seriesDoc = inMemorySeriesDocs[cleanSeriesId]
                    ?: return@synchronized Result.failure(
                        IllegalStateException("المسلسل ($cleanSeriesId) غير موجود في Firestore")
                    )
                val isSeriesPub = (seriesDoc["publicCatalogEligible"] as? Boolean) == true &&
                    (seriesDoc["isPublished"] as? Boolean) == true &&
                    (seriesDoc["publicationStatus"] as? String)?.trim() == "published" &&
                    (readIntegralLongExact(seriesDoc["publishedEpisodesCount"]) ?: 0L) >= 1L &&
                    (readIntegralLongExact(seriesDoc["publishedToAudienceEpisodesCount"]) ?: -1L) ==
                        (readIntegralLongExact(seriesDoc["publishedEpisodesCount"]) ?: 0L) &&
                    (readIntegralLongExact(seriesDoc["rightsExpireAtEpochMs"]) ?: 0L) > estimatedServerNowMs
                if (!isSeriesPub) {
                    return@synchronized Result.failure(
                        IllegalStateException("رفض التعليق: المسلسل ($cleanSeriesId) غير منشور أو انتهت صلاحية حقوقه")
                    )
                }

                val epDoc = inMemoryEpisodeDocs[cleanSeriesId]?.get(cleanEpisodeId)
                    ?: return@synchronized Result.failure(
                        IllegalStateException("الحلقة ($cleanEpisodeId) غير موجودة تحت المسلسل ($cleanSeriesId)")
                    )
                val isEpPub = (epDoc["isPublished"] as? Boolean) == true &&
                    (epDoc["seriesIsPublished"] as? Boolean) == true
                if (!isEpPub) {
                    return@synchronized Result.failure(
                        IllegalStateException("رفض التعليق: الحلقة ($cleanEpisodeId) غير منشورة للجمهور")
                    )
                }

                val storeKey = buildEpisodeCommentsStoreKey(cleanSeriesId, cleanEpisodeId)
                val commentsForEp = inMemoryEpisodeCommentDocs.getOrPut(storeKey) { LinkedHashMap() }
                if (commentsForEp.containsKey(cleanCommentId)) {
                    return@synchronized Result.failure(
                        SecurityException("رفض التعديل: التعليق ($cleanCommentId) موجود مسبقاً ولا يُسمح بتعديله (allow update: if false)")
                    )
                }

                simulatedCommentWriteFailureForTest?.let { return@synchronized Result.failure(it) }

                commentsForEp[cleanCommentId] = payload.toMap()
                Result.success(verifiedComment)
            }
        }

        val db = firestoreOrNull
            ?: return Result.failure(IllegalStateException("Cloud Firestore غير مهيأ"))
        val seriesDocRef = db.collection("series").document(cleanSeriesId)
        val epDocRef = seriesDocRef.collection("episodes").document(cleanEpisodeId)
        val commentDocRef = epDocRef.collection("comments").document(cleanCommentId)
        val managedUserRef = db.collection("managed_users").document(activeUid)

        return try {
            simulatedCommentWriteFailureForTest?.let { throw it }

            val managedSnap = runCatching { managedUserRef.get().await() }.getOrNull()
            if (managedSnap != null && managedSnap.exists() && managedSnap.getBoolean("isSuspended") == true) {
                return Result.failure(
                    SecurityException("رفض الوصول: الحساب موقوف (isSuspended == true) ولا يمكنه نشر تعليقات")
                )
            }

            val seriesSnap = seriesDocRef.get().await()
            if (!seriesSnap.exists()) {
                return Result.failure(IllegalStateException("المسلسل ($cleanSeriesId) غير موجود في Firestore"))
            }
            val sData = seriesSnap.data.orEmpty()
            val isSeriesPub = (sData["publicCatalogEligible"] as? Boolean) == true &&
                (sData["isPublished"] as? Boolean) == true &&
                (sData["publicationStatus"] as? String)?.trim() == "published" &&
                (readIntegralLongExact(sData["publishedEpisodesCount"]) ?: 0L) >= 1L &&
                (readIntegralLongExact(sData["publishedToAudienceEpisodesCount"]) ?: -1L) ==
                    (readIntegralLongExact(sData["publishedEpisodesCount"]) ?: 0L) &&
                (readIntegralLongExact(sData["rightsExpireAtEpochMs"]) ?: 0L) > estimatedServerNowMs
            if (!isSeriesPub) {
                return Result.failure(
                    IllegalStateException("رفض التعليق: المسلسل ($cleanSeriesId) غير منشور أو انتهت صلاحية حقوقه")
                )
            }

            val epSnap = epDocRef.get().await()
            if (!epSnap.exists()) {
                return Result.failure(
                    IllegalStateException("الحلقة ($cleanEpisodeId) غير موجودة تحت المسلسل ($cleanSeriesId)")
                )
            }
            val isEpPub = epSnap.getBoolean("isPublished") == true &&
                epSnap.getBoolean("seriesIsPublished") == true
            if (!isEpPub) {
                return Result.failure(
                    IllegalStateException("رفض التعليق: الحلقة ($cleanEpisodeId) غير منشورة للجمهور")
                )
            }

            commentDocRef.set(payload).await()
            Result.success(verifiedComment)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, commentDocRef.path)
            Result.failure(e)
        }
    }

    /**
     * Posts a user comment to Cloud Firestore under `/series/{seriesId}/episodes/{episodeId}/comments/{commentId}`.
     * Never writes to the invalid `/episodes/{episodeId}/comments` collection and never sends `authorBadge`.
     */
    suspend fun postCommentToFirestore(comment: ReelComment): Boolean {
        val activeUid = resolveActiveAuthUid() ?: return false
        if (activeUid == "local_device") return false
        val cleanEpId = comment.episodeId.trim()
        if (cleanEpId.isEmpty()) return false
        val resolvedSeriesId = comment.seriesId.trim().ifEmpty {
            resolveSeriesIdForEpisode(cleanEpId).orEmpty()
        }
        if (resolvedSeriesId.isEmpty()) return false
        val resolvedUserId = comment.userId.trim().ifEmpty { activeUid }
        val normalizedComment = comment.copy(
            seriesId = resolvedSeriesId,
            userId = resolvedUserId,
            timeAgoLabel = comment.timeAgoLabel.trim().ifEmpty { "الآن" },
            createdAtEpochMs = if (comment.createdAtEpochMs > 0L) {
                comment.createdAtEpochMs
            } else {
                (simulatedServerNowEpochMsOverride ?: System.currentTimeMillis()).coerceAtLeast(1L)
            }
        )
        return createEpisodeCommentInFirestore(normalizedComment).isSuccess
    }

    /**
     * Fetches comments for a specific `(seriesId, episodeId)` from Cloud Firestore under:
     * `/series/{seriesId}/episodes/{episodeId}/comments`
     *
     * Rules & guarantees:
     * - Reads strictly from `/series/{seriesId}/episodes/{episodeId}/comments`.
     * - Enforces read access rule: `isSeriesAndEpisodePublishedInDb(seriesId, episodeId) || isModeratorOrAdmin()`.
     * - Sorts returned comments by `createdAtEpochMs` descending (and deterministically by `id` descending on ties).
     * - Validates every document against [validateEpisodeCommentDocAgainstRules] and filters out any document
     *   whose `seriesId` or `episodeId` does not match the requested path.
     * - Returns `Result<List<ReelComment>>` so callers strictly distinguish between a successful fetch with an
     *   empty list (`Result.success(emptyList())`) and a network/permission failure (`Result.failure(...)`).
     */
    suspend fun fetchEpisodeCommentsFromFirestore(
        seriesId: String,
        episodeId: String
    ): Result<List<ReelComment>> {
        val cleanSeriesId = seriesId.trim()
        val cleanEpisodeId = episodeId.trim()
        if (cleanSeriesId.isEmpty() || cleanSeriesId.length > 128) {
            return Result.failure(IllegalArgumentException("معرف المسلسل (seriesId) غير صالح لجلب التعليقات"))
        }
        if (cleanEpisodeId.isEmpty() || cleanEpisodeId.length > 128) {
            return Result.failure(IllegalArgumentException("معرف الحلقة (episodeId) غير صالح لجلب التعليقات"))
        }

        val delayMs = simulatedCommentOperationDelayMsForTest
        if (delayMs > 0L) {
            kotlinx.coroutines.delay(delayMs)
        }

        val activeUid = resolveActiveAuthUid()
        val estimatedServerNowMs = resolveEstimatedServerNowMs()

        if (isRobolectricWithoutEmulatorEnv) {
            return synchronized(inMemoryFirestoreLock) {
                simulatedCommentReadFailureForTest?.let { return@synchronized Result.failure(it) }

                val isModOrAdmin = isCallerModeratorOrAdminInMemory(activeUid)
                if (!isModOrAdmin) {
                    val seriesDoc = inMemorySeriesDocs[cleanSeriesId]
                        ?: return@synchronized Result.failure(
                            SecurityException("رفض قراءة التعليقات: المسلسل ($cleanSeriesId) غير موجود أو غير منشور")
                        )
                    val isSeriesPub = (seriesDoc["publicCatalogEligible"] as? Boolean) == true &&
                        (seriesDoc["isPublished"] as? Boolean) == true &&
                        (seriesDoc["publicationStatus"] as? String)?.trim() == "published" &&
                        (readIntegralLongExact(seriesDoc["publishedEpisodesCount"]) ?: 0L) >= 1L &&
                        (readIntegralLongExact(seriesDoc["publishedToAudienceEpisodesCount"]) ?: -1L) ==
                            (readIntegralLongExact(seriesDoc["publishedEpisodesCount"]) ?: 0L) &&
                        (readIntegralLongExact(seriesDoc["rightsExpireAtEpochMs"]) ?: 0L) > estimatedServerNowMs
                    val epDoc = inMemoryEpisodeDocs[cleanSeriesId]?.get(cleanEpisodeId)
                    val isEpPub = epDoc != null &&
                        (epDoc["isPublished"] as? Boolean) == true &&
                        (epDoc["seriesIsPublished"] as? Boolean) == true
                    if (!isSeriesPub || !isEpPub) {
                        return@synchronized Result.failure(
                            SecurityException("رفض قراءة التعليقات: المسلسل أو الحلقة غير منشورة للجمهور أو انتهت حقوق النشر")
                        )
                    }
                }

                val storeKey = buildEpisodeCommentsStoreKey(cleanSeriesId, cleanEpisodeId)
                val rawDocs = inMemoryEpisodeCommentDocs[storeKey].orEmpty()
                val validComments = rawDocs.entries.mapNotNull { (docKey, data) ->
                    parseValidatedFirestoreCommentDocument(
                        expectedSeriesId = cleanSeriesId,
                        expectedEpisodeId = cleanEpisodeId,
                        docId = docKey,
                        data = data
                    )
                }.sortedWith(
                    compareByDescending<ReelComment> { it.createdAtEpochMs }
                        .thenByDescending { it.id }
                )
                Result.success(validComments)
            }
        }

        val db = firestoreOrNull
            ?: return Result.failure(IllegalStateException("Cloud Firestore غير مهيأ"))
        val commentsColRef = db.collection("series")
            .document(cleanSeriesId)
            .collection("episodes")
            .document(cleanEpisodeId)
            .collection("comments")

        return try {
            simulatedCommentReadFailureForTest?.let { throw it }

            val querySnapshot = commentsColRef
                .orderBy("createdAtEpochMs", com.google.firebase.firestore.Query.Direction.DESCENDING)
                .get()
                .await()
            val validComments = querySnapshot.documents.mapNotNull { doc ->
                val data = doc.data ?: return@mapNotNull null
                parseValidatedFirestoreCommentDocument(
                    expectedSeriesId = cleanSeriesId,
                    expectedEpisodeId = cleanEpisodeId,
                    docId = doc.id,
                    data = data
                )
            }.sortedWith(
                compareByDescending<ReelComment> { it.createdAtEpochMs }
                    .thenByDescending { it.id }
            )
            Result.success(validComments)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, commentsColRef.path)
            Result.failure(e)
        }
    }

    private fun parseValidatedFirestoreCommentDocument(
        expectedSeriesId: String,
        expectedEpisodeId: String,
        docId: String,
        data: Map<String, Any?>
    ): ReelComment? {
        val validation = validateEpisodeCommentDocAgainstRules(
            expectedSeriesId = expectedSeriesId,
            expectedEpisodeId = expectedEpisodeId,
            expectedCommentId = docId,
            expectedUserId = null,
            data = data
        )
        if (validation.isFailure) return null
        val id = (data["id"] as? String)?.trim() ?: return null
        val sId = (data["seriesId"] as? String)?.trim() ?: return null
        val epId = (data["episodeId"] as? String)?.trim() ?: return null
        val uid = (data["userId"] as? String)?.trim() ?: return null
        val authorName = (data["authorName"] as? String)?.trim() ?: return null
        val message = (data["message"] as? String)?.trim() ?: return null
        val timestampLabel = (data["timestampLabel"] as? String)?.trim() ?: return null
        val createdAt = readIntegralLongExact(data["createdAtEpochMs"]) ?: return null
        if (sId != expectedSeriesId.trim() || epId != expectedEpisodeId.trim()) return null

        return ReelComment(
            id = id,
            seriesId = sId,
            episodeId = epId,
            userId = uid,
            authorName = authorName,
            authorBadge = "عضو موثق",
            text = message,
            timeAgoLabel = timestampLabel,
            createdAtEpochMs = createdAt
        )
    }

    /**
     * Deletes a comment document from Cloud Firestore under:
     * `/series/{seriesId}/episodes/{episodeId}/comments/{commentId}`
     *
     * Strictly enforces `firestore.rules` (`allow delete`):
     * `(isSignedIn() && resource != null && resource.data.userId == request.auth.uid) || isModeratorOrAdmin()`
     * - Comment owner (`resource.data.userId == request.auth.uid`) can delete their own comment.
     * - Moderator / Admin / Primary Owner (`isModeratorOrAdmin()`) can delete any comment.
     * - Unauthenticated/Guest users and non-owner regular users are rejected with `SecurityException` (`PERMISSION_DENIED`).
     * - Never claims success before Firestore confirms deletion.
     */
    suspend fun deleteEpisodeCommentFromFirestore(
        seriesId: String,
        episodeId: String,
        commentId: String
    ): Result<Unit> {
        val activeUid = resolveActiveAuthUid()
        if (activeUid.isNullOrBlank() || activeUid == "local_device") {
            return Result.failure(
                SecurityException("PERMISSION_DENIED: يجب تسجيل الدخول لحذف التعليق (وضع الضيف غير مصرح)")
            )
        }
        val cleanSeriesId = seriesId.trim()
        val cleanEpisodeId = episodeId.trim()
        val cleanCommentId = commentId.trim()
        if (cleanSeriesId.isEmpty() || cleanSeriesId.length > 128) {
            return Result.failure(IllegalArgumentException("معرف المسلسل (seriesId) غير صالح لحذف التعليق"))
        }
        if (cleanEpisodeId.isEmpty() || cleanEpisodeId.length > 128) {
            return Result.failure(IllegalArgumentException("معرف الحلقة (episodeId) غير صالح لحذف التعليق"))
        }
        if (cleanCommentId.isEmpty() || cleanCommentId.length > 128) {
            return Result.failure(IllegalArgumentException("معرف التعليق (commentId) غير صالح"))
        }

        val delayMs = simulatedCommentOperationDelayMsForTest
        if (delayMs > 0L) {
            kotlinx.coroutines.delay(delayMs)
        }

        if (isRobolectricWithoutEmulatorEnv) {
            return synchronized(inMemoryFirestoreLock) {
                val storeKey = buildEpisodeCommentsStoreKey(cleanSeriesId, cleanEpisodeId)
                val commentsForEp = inMemoryEpisodeCommentDocs[storeKey]
                val existingDoc = commentsForEp?.get(cleanCommentId)
                    ?: return@synchronized Result.failure(
                        IllegalStateException("PERMISSION_DENIED: التعليق ($cleanCommentId) غير موجود تحت المسلسل ($cleanSeriesId) والحلقة ($cleanEpisodeId)")
                    )
                val commentOwnerUid = (existingDoc["userId"] as? String)?.trim()
                val isOwnerOfComment = !commentOwnerUid.isNullOrEmpty() && commentOwnerUid == activeUid
                val isModOrAdmin = isCallerModeratorOrAdminInMemory(activeUid)

                if (!isOwnerOfComment && !isModOrAdmin) {
                    return@synchronized Result.failure(
                        SecurityException("PERMISSION_DENIED: غير مصرح للمستخدم ($activeUid) بحذف تعليق يملكه مستخدم آخر ($commentOwnerUid)")
                    )
                }

                simulatedCommentDeleteFailureForTest?.let { return@synchronized Result.failure(it) }

                commentsForEp.remove(cleanCommentId)
                Result.success(Unit)
            }
        }

        val db = firestoreOrNull
            ?: return Result.failure(IllegalStateException("Cloud Firestore غير مهيأ"))
        val commentDocRef = db.collection("series")
            .document(cleanSeriesId)
            .collection("episodes")
            .document(cleanEpisodeId)
            .collection("comments")
            .document(cleanCommentId)

        return try {
            simulatedCommentDeleteFailureForTest?.let { throw it }

            val snap = commentDocRef.get().await()
            if (!snap.exists()) {
                return Result.failure(
                    IllegalStateException("التعليق ($cleanCommentId) غير موجود في Firestore")
                )
            }
            val commentOwnerUid = snap.getString("userId")?.trim()
            val cachedAdmin = getCachedAdminVerification()
            val isModOrAdmin = cachedAdmin.uid == activeUid &&
                cachedAdmin.role.canModerateComments &&
                (cachedAdmin.isVerifiedAdmin || cachedAdmin.role == AdminRole.MODERATOR)
            val isOwnerOfComment = !commentOwnerUid.isNullOrEmpty() && commentOwnerUid == activeUid

            if (!isOwnerOfComment && !isModOrAdmin) {
                return Result.failure(
                    SecurityException("PERMISSION_DENIED: غير مصرح لك بحذف تعليق مستخدم آخر")
                )
            }

            commentDocRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, commentDocRef.path)
            Result.failure(e)
        }
    }

    /**
     * Safe diagnostic self-test for Cloud Firestore:
     * 1. Writes a test document under `/users/{uid}/diagnostics/{probeId}`
     * 2. Reads it back from Firestore and verifies all fields (`probeId`, `userId`, `packageName`)
     * 3. Deletes the test document and verifies it no longer exists.
     */
    suspend fun runFirestoreProbeWriteReadDelete(probeId: String): Result<String> {
        val uid = authOrNull?.currentUser?.uid
            ?: return Result.failure(IllegalStateException("لا توجد جلسة مصادقة نشطة (request.auth == null)"))
        val db = firestoreOrNull
            ?: return Result.failure(IllegalStateException("لم يتم تهيئة Cloud Firestore"))
        val docRef = db.collection("users")
            .document(uid)
            .collection("diagnostics")
            .document(probeId)
        val nowMs = System.currentTimeMillis()
        val payload = mapOf(
            "probeId" to probeId,
            "userId" to uid,
            "packageName" to EXPECTED_PACKAGE_NAME,
            "createdAtEpochMs" to nowMs
        )
        return try {
            docRef.set(payload).await()
            val snapshot = docRef.get().await()
            if (!snapshot.exists()) {
                return Result.failure(IllegalStateException("المستند لم يتم العثور عليه بعد الكتابة"))
            }
            val readProbeId = snapshot.getString("probeId")
            val readPkg = snapshot.getString("packageName")
            if (readProbeId != probeId || readPkg != EXPECTED_PACKAGE_NAME) {
                return Result.failure(
                    IllegalStateException("بيانات المستند المقروءة غير مطابقة: probeId=$readProbeId, pkg=$readPkg")
                )
            }
            docRef.delete().await()
            val afterDelete = docRef.get().await()
            if (afterDelete.exists()) {
                return Result.failure(IllegalStateException("فشل حذف مستند الاختبار من Firestore"))
            }
            Result.success("تمت الكتابة والقراءة والحذف بنجاح في المسار ${docRef.path}")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    private fun handleFirestoreError(
        exception: Exception,
        operationType: OperationType,
        path: String
    ) {
        val rawUid = try {
            authOrNull?.currentUser?.uid ?: resolveActiveAuthUid()
        } catch (_: Throwable) {
            null
        }
        val rawEmail = try {
            authOrNull?.currentUser?.email
        } catch (_: Throwable) {
            null
        }
        val safeUidLabel = if (rawUid.isNullOrBlank() || rawUid == "unauthenticated") {
            "unauthenticated"
        } else {
            "<REDACTED_UID>"
        }
        val safePath = sanitizeRewardDiagnosticMessage(
            rawMessage = path,
            activeUid = rawUid,
            activeEmail = rawEmail
        )
        val safeError = sanitizeRewardDiagnosticMessage(
            rawMessage = exception.message.orEmpty(),
            activeUid = rawUid,
            activeEmail = rawEmail
        )
        Log.w(
            TAG,
            "FirestoreError(op=${operationType.name}, path=$safePath, uid=$safeUidLabel, error=$safeError)"
        )
    }

    private tailrec fun findActivity(context: Context): Activity? {
        return when (context) {
            is Activity -> context
            is ContextWrapper -> {
                val base = context.baseContext ?: return null
                findActivity(base)
            }
            else -> null
        }
    }

    // =========================================================================
    // TRACK 2 — CLOUD REWARDS WALLET & ATOMIC CLAIMS (PHASE 2)
    // =========================================================================

    /**
     * Computes the server-aligned UTC day index matching `currentUtcDayIndex()` in `firestore.rules`:
     * `request.time.toMillis() / 86400000`
     */
    suspend fun resolveEstimatedServerUtcDayIndex(): Long {
        val serverNowMs = resolveEstimatedServerNowMs().coerceAtLeast(0L)
        return serverNowMs / 86_400_000L
    }

    /**
     * Validates a `/reward_wallets/{userId}` document map against `isValidRewardWalletSchema(userId, data)`
     * in `firestore.rules` (Section 6B):
     * - Strictly requires and allows ONLY the 13 approved keys.
     * - Verifies types, bounds, and `freePointsBalance == lifetimeEarnedFreePoints - lifetimeSpentFreePoints`.
     */
    fun validateRewardWalletDocAgainstRules(
        expectedUserId: String,
        data: Map<String, Any?>
    ): Result<Unit> {
        val cleanUid = expectedUserId.trim()
        if (cleanUid.isEmpty()) {
            return Result.failure(SecurityException("المستخدم غير مسجل الدخول"))
        }
        val missing = REQUIRED_REWARD_WALLET_KEYS.filter { it !in data || data[it] == null }
        if (missing.isNotEmpty()) {
            return Result.failure(IllegalArgumentException("وثيقة محفظة المكافآت تفتقد حقولاً إلزامية: $missing"))
        }
        val extra = data.keys - REQUIRED_REWARD_WALLET_KEYS
        if (extra.isNotEmpty()) {
            return Result.failure(IllegalArgumentException("وثيقة محفظة المكافآت تحتوي على حقول غير مسموحة: $extra"))
        }
        val uidVal = data["uid"] as? String
        if (uidVal != cleanUid) {
            return Result.failure(IllegalArgumentException("حقل uid في محفظة المكافآت لا يطابق المستخدم المصادق"))
        }
        val freePoints = readIntegralLongExact(data["freePointsBalance"])
            ?: return Result.failure(IllegalArgumentException("حقل freePointsBalance يجب أن يكون int"))
        val lifetimeEarned = readIntegralLongExact(data["lifetimeEarnedFreePoints"])
            ?: return Result.failure(IllegalArgumentException("حقل lifetimeEarnedFreePoints يجب أن يكون int"))
        val lifetimeSpent = readIntegralLongExact(data["lifetimeSpentFreePoints"])
            ?: return Result.failure(IllegalArgumentException("حقل lifetimeSpentFreePoints يجب أن يكون int"))
        val purchasedCoins = readIntegralLongExact(data["purchasedCoinsBalance"])
            ?: return Result.failure(IllegalArgumentException("حقل purchasedCoinsBalance يجب أن يكون int"))
        val lastDailyDay = readIntegralLongExact(data["lastDailyClaimDayIndex"])
            ?: return Result.failure(IllegalArgumentException("حقل lastDailyClaimDayIndex يجب أن يكون int"))
        val dailyStreak = readIntegralLongExact(data["dailyStreakCount"])
            ?: return Result.failure(IllegalArgumentException("حقل dailyStreakCount يجب أن يكون int"))
        val lastDelta = readIntegralLongExact(data["lastClaimPointsDelta"])
            ?: return Result.failure(IllegalArgumentException("حقل lastClaimPointsDelta يجب أن يكون int"))
        val updatedAt = readIntegralLongExact(data["updatedAtEpochMs"])
            ?: return Result.failure(IllegalArgumentException("حقل updatedAtEpochMs يجب أن يكون int"))

        if (freePoints !in 0L..1_000_000L) {
            return Result.failure(IllegalArgumentException("حقل freePointsBalance خارج النطاق المسموح"))
        }
        if (lifetimeEarned !in 0L..1_000_000L) {
            return Result.failure(IllegalArgumentException("حقل lifetimeEarnedFreePoints خارج النطاق المسموح"))
        }
        if (lifetimeSpent !in 0L..1_000_000L) {
            return Result.failure(IllegalArgumentException("حقل lifetimeSpentFreePoints خارج النطاق المسموح"))
        }
        if (freePoints != lifetimeEarned - lifetimeSpent) {
            return Result.failure(IllegalArgumentException("تعارض حسابي في محفظة المكافآت: freePointsBalance != lifetimeEarnedFreePoints - lifetimeSpentFreePoints"))
        }
        if (purchasedCoins !in 0L..1_000_000L) {
            return Result.failure(IllegalArgumentException("حقل purchasedCoinsBalance خارج النطاق المسموح"))
        }
        if (lastDailyDay !in -1L..100_000L) {
            return Result.failure(IllegalArgumentException("حقل lastDailyClaimDayIndex خارج النطاق المسموح"))
        }
        if (dailyStreak !in 0L..36_500L) {
            return Result.failure(IllegalArgumentException("حقل dailyStreakCount خارج النطاق المسموح"))
        }
        if (data["claimedWatch3Mission"] !is Boolean ||
            data["claimedFav2Mission"] !is Boolean ||
            data["claimedLike2Mission"] !is Boolean
        ) {
            return Result.failure(IllegalArgumentException("حقول حالة المهام في المحفظة يجب أن تكون Boolean"))
        }
        val lastClaimId = data["lastClaimId"] as? String
        if (lastClaimId == null || lastClaimId.length !in 5..160) {
            return Result.failure(IllegalArgumentException("حقل lastClaimId غير صالح"))
        }
        if (lastDelta !in ALLOWED_REWARD_CLAIM_DELTAS) {
            return Result.failure(IllegalArgumentException("قيمة lastClaimPointsDelta ($lastDelta) غير معتمدة"))
        }
        if (updatedAt < 0L) {
            return Result.failure(IllegalArgumentException("حقل updatedAtEpochMs يجب أن يكون >= 0"))
        }
        return Result.success(Unit)
    }

    /**
     * Validates a `/reward_claims/{claimId}` document map against `isValidRewardClaimCreate(claimId)`
     * in `firestore.rules` (Section 6B):
     * - Strictly requires and allows ONLY the 8 approved keys.
     * - Verifies deterministic `claimId`, `uid`, `claimType`, `pointsAwarded`, `dayIndex`, and `evidenceIds`.
     */
    fun validateRewardClaimDocAgainstRules(
        expectedClaimId: String,
        expectedUserId: String,
        expectedDayIndex: Long,
        data: Map<String, Any?>
    ): Result<Unit> {
        val cleanClaimId = expectedClaimId.trim()
        val cleanUid = expectedUserId.trim()
        val missing = REQUIRED_REWARD_CLAIM_KEYS.filter { it !in data || data[it] == null }
        if (missing.isNotEmpty()) {
            return Result.failure(IllegalArgumentException("وثيقة المطالبة تفتقد حقولاً إلزامية: $missing"))
        }
        val extra = data.keys - REQUIRED_REWARD_CLAIM_KEYS
        if (extra.isNotEmpty()) {
            return Result.failure(IllegalArgumentException("وثيقة المطالبة تحتوي على حقول غير مسموحة: $extra"))
        }
        if (data["claimId"] != cleanClaimId) {
            return Result.failure(IllegalArgumentException("حقل claimId لا يطابق معرف الوثيقة"))
        }
        if (data["uid"] != cleanUid) {
            return Result.failure(IllegalArgumentException("حقل uid في المطالبة لا يطابق المستخدم المصادق"))
        }
        val claimTypeWire = data["claimType"] as? String
        val claimType = RewardClaimType.fromWireValue(claimTypeWire)
            ?: return Result.failure(IllegalArgumentException("نوع المطالبة ($claimTypeWire) غير معتمد"))
        val expectedDeterministicId = claimType.expectedClaimId(cleanUid, expectedDayIndex)
        if (cleanClaimId != expectedDeterministicId) {
            return Result.failure(
                IllegalArgumentException("معرف المطالبة ($cleanClaimId) لا يطابق الصيغة الحتمية المعتمدة ($expectedDeterministicId)")
            )
        }
        val pointsAwarded = readIntegralLongExact(data["pointsAwarded"])
            ?: return Result.failure(IllegalArgumentException("حقل pointsAwarded يجب أن يكون int"))
        if (pointsAwarded != claimType.pointsAwarded.toLong()) {
            return Result.failure(
                IllegalArgumentException("قيمة pointsAwarded ($pointsAwarded) لا تطابق القيمة المعتمدة (${claimType.pointsAwarded})")
            )
        }
        val dayIndex = readIntegralLongExact(data["dayIndex"])
            ?: return Result.failure(IllegalArgumentException("حقل dayIndex يجب أن يكون int"))
        if (dayIndex != expectedDayIndex) {
            return Result.failure(
                IllegalArgumentException("حقل dayIndex ($dayIndex) لا يطابق يوم الخادم UTC ($expectedDayIndex)")
            )
        }
        val evidenceRaw = data["evidenceIds"] as? List<*>
            ?: return Result.failure(IllegalArgumentException("حقل evidenceIds يجب أن يكون قائمة"))
        if (evidenceRaw.size != claimType.requiredEvidenceCount) {
            return Result.failure(
                IllegalArgumentException("حجم evidenceIds (${evidenceRaw.size}) لا يطابق العدد المطلوب (${claimType.requiredEvidenceCount})")
            )
        }
        val evidenceStrings = evidenceRaw.map { (it as? String)?.trim().orEmpty() }
        if (evidenceStrings.any { it.isEmpty() || !SLUG_ID_REGEX.matches(it) }) {
            return Result.failure(IllegalArgumentException("قائمة evidenceIds تحتوي على معرف غير صالح"))
        }
        if (evidenceStrings.distinct().size != evidenceStrings.size) {
            return Result.failure(IllegalArgumentException("قائمة evidenceIds تحتوي على معرفات مكررة"))
        }
        val walletBalanceAfter = readIntegralLongExact(data["walletBalanceAfter"])
            ?: return Result.failure(IllegalArgumentException("حقل walletBalanceAfter يجب أن يكون int"))
        if (walletBalanceAfter !in pointsAwarded..1_000_000L) {
            return Result.failure(IllegalArgumentException("حقل walletBalanceAfter خارج النطاق المسموح"))
        }
        val claimedAt = readIntegralLongExact(data["claimedAtEpochMs"])
            ?: return Result.failure(IllegalArgumentException("حقل claimedAtEpochMs يجب أن يكون int"))
        if (claimedAt < 0L) {
            return Result.failure(IllegalArgumentException("حقل claimedAtEpochMs يجب أن يكون >= 0"))
        }
        return Result.success(Unit)
    }

    private fun parseRewardWalletStateFromMap(
        expectedUid: String,
        data: Map<String, Any?>
    ): RewardWalletState? {
        if (validateRewardWalletDocAgainstRules(expectedUid, data).isFailure) return null
        return RewardWalletState(
            uid = expectedUid.trim(),
            freePointsBalance = (readIntegralLongExact(data["freePointsBalance"]) ?: 0L).toInt(),
            lifetimeEarnedFreePoints = (readIntegralLongExact(data["lifetimeEarnedFreePoints"]) ?: 0L).toInt(),
            lifetimeSpentFreePoints = (readIntegralLongExact(data["lifetimeSpentFreePoints"]) ?: 0L).toInt(),
            purchasedCoinsBalance = (readIntegralLongExact(data["purchasedCoinsBalance"]) ?: 0L).toInt(),
            lastDailyClaimDayIndex = readIntegralLongExact(data["lastDailyClaimDayIndex"]) ?: -1L,
            dailyStreakCount = (readIntegralLongExact(data["dailyStreakCount"]) ?: 0L).toInt(),
            claimedWatch3Mission = data["claimedWatch3Mission"] as? Boolean ?: false,
            claimedFav2Mission = data["claimedFav2Mission"] as? Boolean ?: false,
            claimedLike2Mission = data["claimedLike2Mission"] as? Boolean ?: false,
            lastClaimId = (data["lastClaimId"] as? String).orEmpty(),
            lastClaimPointsDelta = (readIntegralLongExact(data["lastClaimPointsDelta"]) ?: 0L).toInt(),
            updatedAtEpochMs = readIntegralLongExact(data["updatedAtEpochMs"]) ?: 0L,
            existsInCloud = true
        )
    }

    private fun rewardWalletStateToFirestoreMap(wallet: RewardWalletState): Map<String, Any> = mapOf(
        "uid" to wallet.uid.trim(),
        "freePointsBalance" to wallet.freePointsBalance.toLong(),
        "lifetimeEarnedFreePoints" to wallet.lifetimeEarnedFreePoints.toLong(),
        "lifetimeSpentFreePoints" to wallet.lifetimeSpentFreePoints.toLong(),
        "purchasedCoinsBalance" to wallet.purchasedCoinsBalance.toLong(),
        "lastDailyClaimDayIndex" to wallet.lastDailyClaimDayIndex,
        "dailyStreakCount" to wallet.dailyStreakCount.toLong(),
        "claimedWatch3Mission" to wallet.claimedWatch3Mission,
        "claimedFav2Mission" to wallet.claimedFav2Mission,
        "claimedLike2Mission" to wallet.claimedLike2Mission,
        "lastClaimId" to wallet.lastClaimId,
        "lastClaimPointsDelta" to wallet.lastClaimPointsDelta.toLong(),
        "updatedAtEpochMs" to wallet.updatedAtEpochMs
    )

    private fun rewardClaimRecordToFirestoreMap(claim: RewardClaimRecord): Map<String, Any> = mapOf(
        "claimId" to claim.claimId.trim(),
        "uid" to claim.uid.trim(),
        "claimType" to claim.claimType.wireValue,
        "pointsAwarded" to claim.pointsAwarded.toLong(),
        "dayIndex" to claim.dayIndex,
        "evidenceIds" to claim.evidenceIds,
        "walletBalanceAfter" to claim.walletBalanceAfter.toLong(),
        "claimedAtEpochMs" to claim.claimedAtEpochMs
    )

    // =========================================================================
    // ZERO-PII REWARD CLAIM STAGE DIAGNOSTICS (CLAIM_READ, WALLET_READ, TX_COMMIT, CLOCK_RETRY)
    // =========================================================================
    enum class RewardClaimDiagnosticStage {
        CLAIM_READ,
        WALLET_READ,
        TX_COMMIT,
        CLOCK_RETRY
    }

    private val sanitizedRewardStageDiagnosticsLog = ArrayDeque<String>()

    fun sanitizeRewardDiagnosticMessage(
        rawMessage: String,
        activeUid: String? = null,
        activeEmail: String? = null
    ): String {
        if (rawMessage.isBlank()) return "EMPTY_ERROR"
        var sanitized = rawMessage
        val cleanEmail = activeEmail?.trim().orEmpty()
        if (cleanEmail.isNotEmpty()) {
            sanitized = sanitized.replace(cleanEmail, "<REDACTED_EMAIL>", ignoreCase = true)
        }
        sanitized = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
            .replace(sanitized, "<REDACTED_EMAIL>")
        sanitized = Regex("AIza[A-Za-z0-9_-]{25,}")
            .replace(sanitized, "<REDACTED_KEY>")
        sanitized = Regex("(?i)\\b(Bearer|token|idToken|accessToken|apiKey|secret)\\s*[=:]?\\s*[A-Za-z0-9._-]{12,}")
            .replace(sanitized) { match ->
                val key = match.groupValues.getOrNull(1).orEmpty()
                "$key=<REDACTED_TOKEN>"
            }
        sanitized = Regex("(ledger_daily|daily)_[A-Za-z0-9_-]+_(\\d+)")
            .replace(sanitized) { match ->
                val prefix = match.groupValues.getOrNull(1).orEmpty()
                "${prefix}_<REDACTED_UID>_<DAY>"
            }
        sanitized = Regex("(ledger_mission|mission)_[A-Za-z0-9_-]+_(watch_3|fav_2|like_2)")
            .replace(sanitized) { match ->
                val prefix = match.groupValues.getOrNull(1).orEmpty()
                val suffix = match.groupValues.getOrNull(2).orEmpty()
                "${prefix}_<REDACTED_UID>_$suffix"
            }
        sanitized = Regex("(reward_wallets|reward_claims|reward_ledger|reward_redemptions|users|managed_users|admins)/[A-Za-z0-9_+-]+")
            .replace(sanitized) { match ->
                val collection = match.groupValues.getOrNull(1).orEmpty()
                "$collection/<REDACTED_ID>"
            }
        sanitized = Regex("(?i)\\b(uid|userId)\\s*[=:]\\s*[A-Za-z0-9_-]+")
            .replace(sanitized) { match ->
                val key = match.groupValues.getOrNull(1).orEmpty()
                "$key=<REDACTED_UID>"
            }
        val cleanUid = activeUid?.trim().orEmpty()
        if (cleanUid.isNotEmpty() && cleanUid != "local_device") {
            sanitized = sanitized.replace(cleanUid, "<REDACTED_UID>", ignoreCase = true)
        }
        return sanitized
    }

    private fun resolveRewardDiagnosticErrorCode(error: Throwable?): String {
        if (error == null) return "UNKNOWN_ERROR"
        val fnEx = (error as? FirebaseFunctionsException)
            ?: (error.cause as? FirebaseFunctionsException)
        if (fnEx != null) {
            return fnEx.code.name
        }
        val fsEx = (error as? com.google.firebase.firestore.FirebaseFirestoreException)
            ?: (error.cause as? com.google.firebase.firestore.FirebaseFirestoreException)
        if (fsEx != null) {
            return fsEx.code.name
        }
        val msg = error.message.orEmpty()
        return when {
            msg.contains("ALREADY_CLAIMED", ignoreCase = true) -> "ALREADY_CLAIMED"
            msg.contains("INSUFFICIENT_EVIDENCE", ignoreCase = true) -> "INSUFFICIENT_EVIDENCE"
            msg.contains("INVALID_EVIDENCE", ignoreCase = true) -> "INVALID_EVIDENCE"
            msg.contains("REWARDS_DISABLED", ignoreCase = true) -> "REWARDS_DISABLED"
            msg.contains("MISSION_DISABLED", ignoreCase = true) -> "MISSION_DISABLED"
            msg.contains("REWARD_CONFIG_MISSING", ignoreCase = true) -> "REWARD_CONFIG_MISSING"
            msg.contains("USER_SUSPENDED", ignoreCase = true) ||
                msg.contains("ACCOUNT_SUSPENDED", ignoreCase = true) -> "USER_SUSPENDED"
            msg.contains("NOT_FOUND", ignoreCase = true) -> "NOT_FOUND"
            msg.contains("FAILED_PRECONDITION", ignoreCase = true) -> "FAILED_PRECONDITION"
            msg.contains("UNAUTHENTICATED", ignoreCase = true) -> "UNAUTHENTICATED"
            msg.contains("INVALID_ARGUMENT", ignoreCase = true) -> "INVALID_ARGUMENT"
            msg.contains("PERMISSION_DENIED", ignoreCase = true) ||
                msg.contains("Missing or insufficient permissions", ignoreCase = true) ||
                error is SecurityException -> "PERMISSION_DENIED"
            msg.contains("UNAVAILABLE", ignoreCase = true) -> "UNAVAILABLE"
            msg.contains("DEADLINE_EXCEEDED", ignoreCase = true) ||
                msg.contains("timeout", ignoreCase = true) -> "DEADLINE_EXCEEDED"
            msg.contains("ABORTED", ignoreCase = true) -> "ABORTED"
            msg.contains("INTERNAL", ignoreCase = true) -> "INTERNAL"
            msg.contains("غير صالحة", ignoreCase = true) ||
                msg.contains("غير متوافقة", ignoreCase = true) -> "INVALID_WALLET_SCHEMA"
            else -> error::class.java.simpleName.ifBlank { "UNKNOWN_ERROR" }
        }
    }

    internal fun recordSanitizedRewardStageDiagnostic(
        stage: String,
        attempt: Int,
        claimTypeWireValue: String,
        errorCode: String,
        rawErrorMessage: String,
        activeUid: String? = resolveActiveAuthUid(),
        activeEmail: String? = runCatching { authOrNull?.currentUser?.email }.getOrNull()
    ): String {
        val safeDetail = sanitizeRewardDiagnosticMessage(
            rawMessage = rawErrorMessage,
            activeUid = activeUid,
            activeEmail = activeEmail
        )
        val entry = "[REWARD_STAGE_DIAG] stage=$stage attempt=$attempt claimType=$claimTypeWireValue code=$errorCode detail=$safeDetail"
        synchronized(sanitizedRewardStageDiagnosticsLog) {
            if (sanitizedRewardStageDiagnosticsLog.size >= 50) {
                sanitizedRewardStageDiagnosticsLog.removeFirst()
            }
            sanitizedRewardStageDiagnosticsLog.addLast(entry)
        }
        runCatching { Log.w("RewardClaimDiag", entry) }
        return entry
    }

    fun getSanitizedRewardStageDiagnosticsLog(): List<String> =
        synchronized(sanitizedRewardStageDiagnosticsLog) {
            sanitizedRewardStageDiagnosticsLog.toList()
        }

    fun getStructuredSanitizedRewardStageDiagnostics(): List<com.example.model.RewardStageDiagnosticEntry> =
        getSanitizedRewardStageDiagnosticsLog().mapNotNull { line ->
            com.example.model.RewardStageDiagnosticEntry.parseFromSanitizedLine(line)
        }

    fun clearSanitizedRewardStageDiagnosticsLogForTest() {
        synchronized(sanitizedRewardStageDiagnosticsLog) {
            sanitizedRewardStageDiagnosticsLog.clear()
        }
    }

    /**
     * Reads `/reward_wallets/{uid}` from Cloud Firestore for the currently authenticated user.
     * - Returns `Result.success(null)` if the user is authenticated and not suspended, but has no wallet document yet
     *   (meaning their verified balance is 0 free points and 0 purchased coins).
     * - Returns `Result.failure(...)` if unauthenticated, in Guest mode (`local_device`), suspended, or on read error.
     */
    suspend fun fetchRewardWalletFromFirestore(): Result<RewardWalletState?> {
        val activeUid = resolveActiveAuthUid()
        if (activeUid.isNullOrBlank() || activeUid == "local_device") {
            val guestErr = SecurityException("PERMISSION_DENIED: لا توجد جلسة مستخدم مصادق لقراءة محفظة المكافآت")
            recordSanitizedRewardStageDiagnostic(
                stage = RewardClaimDiagnosticStage.WALLET_READ.name,
                attempt = 1,
                claimTypeWireValue = "WALLET_SYNC",
                errorCode = resolveRewardDiagnosticErrorCode(guestErr),
                rawErrorMessage = guestErr.message.orEmpty(),
                activeUid = activeUid
            )
            return Result.failure(guestErr)
        }

        if (isRobolectricWithoutEmulatorEnv) {
            val delayMs = simulatedRewardWalletReadDelayMsForTest
            if (delayMs > 0L) {
                kotlinx.coroutines.delay(delayMs)
            }
            return synchronized(inMemoryFirestoreLock) {
                simulatedRewardWalletReadFailureForTest?.let { simErr ->
                    recordSanitizedRewardStageDiagnostic(
                        stage = RewardClaimDiagnosticStage.WALLET_READ.name,
                        attempt = 1,
                        claimTypeWireValue = "WALLET_SYNC",
                        errorCode = resolveRewardDiagnosticErrorCode(simErr),
                        rawErrorMessage = simErr.message.orEmpty(),
                        activeUid = activeUid
                    )
                    return@synchronized Result.failure(simErr)
                }
                if (isInMemoryUserSuspendedLocked(activeUid)) {
                    val suspErr = SecurityException("PERMISSION_DENIED: الحساب موقوف ولا يمكنه قراءة محفظة المكافآت")
                    recordSanitizedRewardStageDiagnostic(
                        stage = RewardClaimDiagnosticStage.WALLET_READ.name,
                        attempt = 1,
                        claimTypeWireValue = "WALLET_SYNC",
                        errorCode = resolveRewardDiagnosticErrorCode(suspErr),
                        rawErrorMessage = suspErr.message.orEmpty(),
                        activeUid = activeUid
                    )
                    return@synchronized Result.failure(suspErr)
                }
                val rawDoc = inMemoryRewardWalletsDocs[activeUid]
                    ?: return@synchronized Result.success(null)
                val parsed = parseRewardWalletStateFromMap(activeUid, rawDoc)
                    ?: run {
                        val schemaErr = IllegalStateException("وثيقة محفظة المكافآت المخزنة للمستخدم ($activeUid) غير متوافقة مع القواعد")
                        recordSanitizedRewardStageDiagnostic(
                            stage = RewardClaimDiagnosticStage.WALLET_READ.name,
                            attempt = 1,
                            claimTypeWireValue = "WALLET_SYNC",
                            errorCode = resolveRewardDiagnosticErrorCode(schemaErr),
                            rawErrorMessage = schemaErr.message.orEmpty(),
                            activeUid = activeUid
                        )
                        return@synchronized Result.failure(schemaErr)
                    }
                Result.success(parsed)
            }
        }

        val db = firestoreOrNull
            ?: return Result.failure(IllegalStateException("خدمة Cloud Firestore غير متاحة"))
        val currentUser = authOrNull?.currentUser
        val currentAuthUid = currentUser?.uid?.trim()?.takeIf { it.isNotEmpty() }
        if (currentAuthUid != null && currentAuthUid != activeUid) {
            val mismatchErr = SecurityException("PERMISSION_DENIED: تعارض بين معرف الجلسة النشطة ومعرف حساب Firebase Auth")
            recordSanitizedRewardStageDiagnostic(
                stage = RewardClaimDiagnosticStage.WALLET_READ.name,
                attempt = 1,
                claimTypeWireValue = "WALLET_SYNC",
                errorCode = resolveRewardDiagnosticErrorCode(mismatchErr),
                rawErrorMessage = mismatchErr.message.orEmpty(),
                activeUid = activeUid
            )
            return Result.failure(mismatchErr)
        }
        if (currentUser != null) {
            runCatching { currentUser.getIdToken(false).await() }
        }
        val docRef = db.collection("reward_wallets").document(activeUid)
        return try {
            val snap = try {
                docRef.get().await()
            } catch (readErr: Exception) {
                if (readErr is CancellationException) throw readErr
                if (currentUser != null && isPermissionDeniedFirestoreException(readErr)) {
                    runCatching { currentUser.getIdToken(true).await() }
                    docRef.get().await()
                } else if (isTransientRewardReadFirestoreException(readErr)) {
                    kotlinx.coroutines.delay(120L)
                    docRef.get().await()
                } else {
                    throw readErr
                }
            }
            if (!snap.exists()) {
                return Result.success(null)
            }
            val rawMap = snap.data.orEmpty()
            val parsed = parseRewardWalletStateFromMap(activeUid, rawMap)
                ?: run {
                    val schemaErr = IllegalStateException("وثيقة محفظة المكافآت في Firestore غير صالحة وفق المخطط المعتمد")
                    recordSanitizedRewardStageDiagnostic(
                        stage = RewardClaimDiagnosticStage.WALLET_READ.name,
                        attempt = 1,
                        claimTypeWireValue = "WALLET_SYNC",
                        errorCode = resolveRewardDiagnosticErrorCode(schemaErr),
                        rawErrorMessage = schemaErr.message.orEmpty(),
                        activeUid = activeUid
                    )
                    return Result.failure(schemaErr)
                }
            Result.success(parsed)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            recordSanitizedRewardStageDiagnostic(
                stage = RewardClaimDiagnosticStage.WALLET_READ.name,
                attempt = 1,
                claimTypeWireValue = "WALLET_SYNC",
                errorCode = resolveRewardDiagnosticErrorCode(e),
                rawErrorMessage = e.message.orEmpty(),
                activeUid = activeUid
            )
            handleFirestoreError(e, OperationType.GET, docRef.path)
            Result.failure(e)
        }
    }

    private fun isTransientRewardReadFirestoreException(error: Throwable?): Boolean {
        if (error == null) return false
        val fsEx = error as? com.google.firebase.firestore.FirebaseFirestoreException
        if (fsEx != null) {
            return fsEx.code == com.google.firebase.firestore.FirebaseFirestoreException.Code.UNAVAILABLE ||
                fsEx.code == com.google.firebase.firestore.FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ||
                fsEx.code == com.google.firebase.firestore.FirebaseFirestoreException.Code.INTERNAL
        }
        val msg = error.message.orEmpty()
        return msg.contains("UNAVAILABLE", ignoreCase = true) ||
            msg.contains("DEADLINE_EXCEEDED", ignoreCase = true)
    }

    private fun isSeriesDocPublishedInMemoryLocked(
        seriesId: String,
        serverNowMs: Long
    ): Boolean {
        val cleanSeriesId = seriesId.trim()
        if (!SLUG_ID_REGEX.matches(cleanSeriesId)) return false
        val seriesDoc = inMemorySeriesDocs[cleanSeriesId] ?: return false
        return (seriesDoc["publicCatalogEligible"] as? Boolean) == true &&
            (seriesDoc["isPublished"] as? Boolean) == true &&
            (seriesDoc["publicationStatus"] as? String)?.trim() == "published" &&
            (readIntegralLongExact(seriesDoc["publishedEpisodesCount"]) ?: 0L) >= 1L &&
            (readIntegralLongExact(seriesDoc["publishedToAudienceEpisodesCount"]) ?: -1L) ==
                (readIntegralLongExact(seriesDoc["publishedEpisodesCount"]) ?: 0L) &&
            (readIntegralLongExact(seriesDoc["rightsExpireAtEpochMs"]) ?: 0L) > serverNowMs
    }

    private fun isSeriesAndEpisodePublishedInMemoryLocked(
        seriesId: String,
        episodeId: String,
        serverNowMs: Long
    ): Boolean {
        val cleanSeriesId = seriesId.trim()
        val cleanEpId = episodeId.trim()
        if (!isSeriesDocPublishedInMemoryLocked(cleanSeriesId, serverNowMs)) return false
        if (!SLUG_ID_REGEX.matches(cleanEpId)) return false
        val epDoc = inMemoryEpisodeDocs[cleanSeriesId]?.get(cleanEpId) ?: return false
        return (epDoc["isPublished"] as? Boolean) == true &&
            (epDoc["seriesIsPublished"] as? Boolean) == true
    }

    private fun isSingleWatchHistoryDocValidInMemoryLocked(
        uid: String,
        epId: String,
        serverNowMs: Long
    ): Boolean {
        val cleanUid = uid.trim()
        val cleanEpId = epId.trim()
        if (!SLUG_ID_REGEX.matches(cleanEpId)) return false
        val data = inMemoryUserWatchHistoryDocs[cleanUid]?.get(cleanEpId) ?: return false
        if (data.keys != REQUIRED_WATCH_HISTORY_KEYS) return false
        if (data["userId"] != cleanUid) return false
        if (data["episodeId"] != cleanEpId) return false
        val seriesId = (data["seriesId"] as? String)?.trim().orEmpty()
        if (!SLUG_ID_REGEX.matches(seriesId)) return false
        val epNum = readIntegralLongExact(data["episodeNumber"]) ?: return false
        if (epNum !in 1L..50_000L) return false
        val posMs = readIntegralLongExact(data["positionMs"]) ?: return false
        val durMs = readIntegralLongExact(data["durationMs"]) ?: return false
        val updatedAt = readIntegralLongExact(data["updatedAtEpochMs"]) ?: return false
        if (posMs < 0L || durMs !in 1_000L..86_400_000L || posMs > durMs || updatedAt < 0L) return false
        val qualifiesThreshold = (posMs >= 3_000L) || (posMs * 100L >= durMs * 15L)
        if (!qualifiesThreshold) return false
        if (!isSeriesAndEpisodePublishedInMemoryLocked(seriesId, cleanEpId, serverNowMs)) return false

        val epDoc = inMemoryEpisodeDocs[seriesId]?.get(cleanEpId) ?: return false

        // Phase 2L-2E-1R-FIX: Strict catalog duration and episodeNumber parity
        val catalogDurationSeconds = readIntegralLongExact(epDoc["durationSeconds"]) ?: return false
        if (catalogDurationSeconds !in 1L..14_400L) return false
        if (durMs != catalogDurationSeconds * 1_000L) return false
        val catalogEpNum = readIntegralLongExact(epDoc["episodeNumber"]) ?: return false
        if (catalogEpNum !in 1L..50_000L || epNum != catalogEpNum) return false

        // Phase 2L-2E-1: Strict lock metadata validation (Fail-Closed)
        val isLockedByDefault = epDoc["isLockedByDefault"]
        if (isLockedByDefault !is Boolean) return false
        val unlockCostCoins = readIntegralLongExact(epDoc["unlockCostCoins"]) ?: return false
        if (!isLockedByDefault) {
            return unlockCostCoins == 0L
        }
        if (unlockCostCoins !in 1L..MAX_EPISODE_UNLOCK_POINTS_COST) return false

        // Phase 2L-2E-1 & 2L-2E-1R-FIX: For locked episodes, require a matching valid unlock receipt and ledger record
        val expectedRedemptionId = try {
            buildEpisodeUnlockRedemptionId(cleanUid, seriesId, cleanEpId)
        } catch (_: Exception) {
            return false
        }
        val expectedLedgerEntryId = try {
            buildEpisodeUnlockLedgerEntryId(cleanUid, seriesId, cleanEpId)
        } catch (_: Exception) {
            return false
        }

        val redemptionDoc = inMemoryRewardRedemptionsDocs[expectedRedemptionId] ?: return false
        val ledgerDoc = inMemoryRewardLedgerDocs[expectedLedgerEntryId] ?: return false

        val parsedReceipt = validateAndParseEpisodeUnlockReceiptForTarget(
            docId = expectedRedemptionId,
            expectedUid = cleanUid,
            expectedSeriesId = seriesId,
            expectedEpisodeId = cleanEpId,
            data = redemptionDoc,
            expectedPointsCost = unlockCostCoins.toInt()
        ).getOrElse { return false }

        // Phase 2L-2E-1R-FIX: Enforce receipt timestamp ordering (redemption.createdAtEpochMs <= evidenceData.updatedAtEpochMs)
        if (parsedReceipt.createdAtEpochMs > updatedAt) return false

        val ledgerValid = isEpisodeUnlockLedgerDocValidForTarget(
            expectedLedgerEntryId = expectedLedgerEntryId,
            expectedRedemptionId = expectedRedemptionId,
            expectedUid = cleanUid,
            expectedPointsCost = unlockCostCoins,
            expectedCreatedAtEpochMs = parsedReceipt.createdAtEpochMs,
            expectedCreatedAt = parsedReceipt.createdAt,
            ledgerData = ledgerDoc
        )
        return ledgerValid
    }

    private fun isEpisodeUnlockLedgerDocValidForTarget(
        expectedLedgerEntryId: String,
        expectedRedemptionId: String,
        expectedUid: String,
        expectedPointsCost: Long,
        expectedCreatedAtEpochMs: Long,
        expectedCreatedAt: String,
        ledgerData: Map<String, Any?>?
    ): Boolean {
        if (ledgerData == null) return false
        val ledgerCreatedAt = ledgerData["createdAt"]
        val createdAtMatches = ledgerCreatedAt == null || ledgerCreatedAt == expectedCreatedAt
        return ledgerData["entryId"] == expectedLedgerEntryId &&
            ledgerData["uid"] == expectedUid &&
            ledgerData["txType"] == "DEBIT_REDEMPTION" &&
            ledgerData["referenceId"] == expectedRedemptionId &&
            readIntegralLongExact(ledgerData["pointsDelta"]) == -expectedPointsCost &&
            readIntegralLongExact(ledgerData["createdAtEpochMs"]) == expectedCreatedAtEpochMs &&
            createdAtMatches
    }

    private fun isSingleFavoriteDocValidInMemoryLocked(
        uid: String,
        seriesId: String,
        serverNowMs: Long
    ): Boolean {
        val cleanUid = uid.trim()
        val cleanSeriesId = seriesId.trim()
        if (!SLUG_ID_REGEX.matches(cleanSeriesId)) return false
        val data = inMemoryUserFavoritesDocs[cleanUid]?.get(cleanSeriesId) ?: return false
        if (data.keys != REQUIRED_USER_FAVORITE_KEYS) return false
        if (data["userId"] != cleanUid) return false
        if (data["seriesId"] != cleanSeriesId) return false
        val addedAt = readIntegralLongExact(data["addedAtEpochMs"]) ?: return false
        if (addedAt < 0L) return false
        return isSeriesDocPublishedInMemoryLocked(cleanSeriesId, serverNowMs)
    }

    private fun isSingleLikeDocValidInMemoryLocked(
        uid: String,
        epId: String,
        serverNowMs: Long
    ): Boolean {
        val cleanUid = uid.trim()
        val cleanEpId = epId.trim()
        if (!SLUG_ID_REGEX.matches(cleanEpId)) return false
        val data = inMemoryUserLikesDocs[cleanUid]?.get(cleanEpId) ?: return false
        if (data.keys != REQUIRED_USER_LIKE_KEYS) return false
        if (data["userId"] != cleanUid) return false
        if (data["episodeId"] != cleanEpId) return false
        if (data["isLiked"] != true) return false
        val updatedAt = readIntegralLongExact(data["updatedAtEpochMs"]) ?: return false
        if (updatedAt < 0L) return false
        val seriesId = (data["seriesId"] as? String)?.trim().orEmpty()
        if (!SLUG_ID_REGEX.matches(seriesId)) return false
        return isSeriesAndEpisodePublishedInMemoryLocked(seriesId, cleanEpId, serverNowMs)
    }

    /**
     * Resolves all qualified evidence document IDs in Firestore for the active user and given [claimType]
     * that satisfy `isWatch3EvidenceValid`, `isFav2EvidenceValid`, or `isLike2EvidenceValid` in `firestore.rules`.
     */
    suspend fun resolveQualifiedRewardEvidenceIdsFromFirestore(
        claimType: RewardClaimType
    ): Result<List<String>> {
        val activeUid = resolveActiveAuthUid()
        if (activeUid.isNullOrBlank() || activeUid == "local_device") {
            return Result.failure(
                SecurityException("PERMISSION_DENIED: يجب تسجيل الدخول للتحقق من أدلة المكافآت")
            )
        }
        if (claimType == RewardClaimType.DAILY_CHECKIN) {
            return Result.success(emptyList())
        }
        val serverNowMs = resolveEstimatedServerNowMs()

        if (isRobolectricWithoutEmulatorEnv) {
            return synchronized(inMemoryFirestoreLock) {
                if (isInMemoryUserSuspendedLocked(activeUid)) {
                    return@synchronized Result.failure(
                        SecurityException("PERMISSION_DENIED: الحساب موقوف")
                    )
                }
                val qualifiedIds = when (claimType) {
                    RewardClaimType.DAILY_CHECKIN -> emptyList()
                    RewardClaimType.MISSION_WATCH_3 -> {
                        inMemoryUserWatchHistoryDocs[activeUid].orEmpty().keys
                            .filter { epId -> isSingleWatchHistoryDocValidInMemoryLocked(activeUid, epId, serverNowMs) }
                            .sorted()
                    }
                    RewardClaimType.MISSION_FAV_2 -> {
                        inMemoryUserFavoritesDocs[activeUid].orEmpty().keys
                            .filter { sId -> isSingleFavoriteDocValidInMemoryLocked(activeUid, sId, serverNowMs) }
                            .sorted()
                    }
                    RewardClaimType.MISSION_LIKE_2 -> {
                        inMemoryUserLikesDocs[activeUid].orEmpty().keys
                            .filter { epId -> isSingleLikeDocValidInMemoryLocked(activeUid, epId, serverNowMs) }
                            .sorted()
                    }
                }
                Result.success(qualifiedIds)
            }
        }

        val db = firestoreOrNull
            ?: return Result.failure(IllegalStateException("خدمة Cloud Firestore غير متاحة"))
        val currentUser = authOrNull?.currentUser
        if (currentUser != null) {
            runCatching { currentUser.getIdToken(false).await() }
        }
        return try {
            when (claimType) {
                RewardClaimType.DAILY_CHECKIN -> Result.success(emptyList())
                RewardClaimType.MISSION_WATCH_3 -> {
                    val snap = db.collection("users")
                        .document(activeUid)
                        .collection("watch_history")
                        .get()
                        .await()
                    val validEpIds = mutableListOf<String>()
                    val seriesCache = mutableMapOf<String, Boolean>()
                    val episodeDocCache = mutableMapOf<String, Map<String, Any?>?>()
                    for (doc in snap.documents) {
                        val data = doc.data ?: continue
                        val epId = doc.id.trim()
                        if (!SLUG_ID_REGEX.matches(epId)) continue
                        if (data.keys != REQUIRED_WATCH_HISTORY_KEYS) continue
                        if (data["userId"] != activeUid || data["episodeId"] != epId) continue
                        val seriesId = (data["seriesId"] as? String)?.trim().orEmpty()
                        if (!SLUG_ID_REGEX.matches(seriesId)) continue
                        val epNum = readIntegralLongExact(data["episodeNumber"]) ?: continue
                        val posMs = readIntegralLongExact(data["positionMs"]) ?: continue
                        val durMs = readIntegralLongExact(data["durationMs"]) ?: continue
                        val updatedAt = readIntegralLongExact(data["updatedAtEpochMs"]) ?: continue
                        if (epNum !in 1L..50_000L || posMs < 0L || durMs !in 1_000L..86_400_000L || posMs > durMs || updatedAt < 0L) continue
                        if (!(posMs >= 3_000L || posMs * 100L >= durMs * 15L)) continue
                        val seriesPub = seriesCache.getOrPut(seriesId) {
                            isSeriesDocumentPublishedInFirestore(db, seriesId, serverNowMs)
                        }
                        if (!seriesPub) continue

                        val epCacheKey = "$seriesId/$epId"
                        val epData = episodeDocCache.getOrPut(epCacheKey) {
                            fetchPublishedEpisodeDataFromFirestore(db, seriesId, epId)
                        } ?: continue

                        // Phase 2L-2E-1R-FIX: Strict catalog duration and episodeNumber parity
                        val catalogDurationSeconds = readIntegralLongExact(epData["durationSeconds"]) ?: continue
                        if (catalogDurationSeconds !in 1L..14_400L) continue
                        if (durMs != catalogDurationSeconds * 1_000L) continue
                        val catalogEpNum = readIntegralLongExact(epData["episodeNumber"]) ?: continue
                        if (catalogEpNum !in 1L..50_000L || epNum != catalogEpNum) continue

                        // Phase 2L-2E-1: Strict lock metadata validation (Fail-Closed)
                        val isLockedByDefault = epData["isLockedByDefault"]
                        if (isLockedByDefault !is Boolean) continue
                        val unlockCostCoins = readIntegralLongExact(epData["unlockCostCoins"]) ?: continue
                        if (!isLockedByDefault) {
                            if (unlockCostCoins != 0L) continue
                            validEpIds.add(epId)
                            continue
                        }
                        if (unlockCostCoins !in 1L..MAX_EPISODE_UNLOCK_POINTS_COST) continue

                        // Phase 2L-2E-1 & 2L-2E-1R-FIX: For locked episodes, verify deterministic unlock receipt and ledger record
                        val isLockedAuthorized = isLockedEpisodeAuthorizedByReceiptAndLedgerInFirestore(
                            db = db,
                            uid = activeUid,
                            seriesId = seriesId,
                            episodeId = epId,
                            expectedPointsCost = unlockCostCoins,
                            watchHistoryUpdatedAtEpochMs = updatedAt
                        )
                        if (!isLockedAuthorized) continue

                        validEpIds.add(epId)
                    }
                    Result.success(validEpIds.distinct().sorted())
                }
                RewardClaimType.MISSION_FAV_2 -> {
                    val snap = db.collection("users")
                        .document(activeUid)
                        .collection("favorites")
                        .get()
                        .await()
                    val validSeriesIds = mutableListOf<String>()
                    for (doc in snap.documents) {
                        val data = doc.data ?: continue
                        val seriesId = doc.id.trim()
                        if (!SLUG_ID_REGEX.matches(seriesId)) continue
                        if (data.keys != REQUIRED_USER_FAVORITE_KEYS) continue
                        if (data["userId"] != activeUid || data["seriesId"] != seriesId) continue
                        val addedAt = readIntegralLongExact(data["addedAtEpochMs"]) ?: continue
                        if (addedAt < 0L) continue
                        if (!isSeriesDocumentPublishedInFirestore(db, seriesId, serverNowMs)) continue
                        validSeriesIds.add(seriesId)
                    }
                    Result.success(validSeriesIds.distinct().sorted())
                }
                RewardClaimType.MISSION_LIKE_2 -> {
                    val snap = db.collection("users")
                        .document(activeUid)
                        .collection("likes")
                        .get()
                        .await()
                    val validEpIds = mutableListOf<String>()
                    val seriesCache = mutableMapOf<String, Boolean>()
                    for (doc in snap.documents) {
                        val data = doc.data ?: continue
                        val epId = doc.id.trim()
                        if (!SLUG_ID_REGEX.matches(epId)) continue
                        if (data.keys != REQUIRED_USER_LIKE_KEYS) continue
                        if (data["userId"] != activeUid || data["episodeId"] != epId || data["isLiked"] != true) continue
                        val updatedAt = readIntegralLongExact(data["updatedAtEpochMs"]) ?: continue
                        if (updatedAt < 0L) continue
                        val seriesId = (data["seriesId"] as? String)?.trim().orEmpty()
                        if (!SLUG_ID_REGEX.matches(seriesId)) continue
                        val seriesPub = seriesCache.getOrPut(seriesId) {
                            isSeriesDocumentPublishedInFirestore(db, seriesId, serverNowMs)
                        }
                        if (!seriesPub) continue
                        if (!isEpisodeDocumentPublishedInFirestore(db, seriesId, epId)) continue
                        validEpIds.add(epId)
                    }
                    Result.success(validEpIds.distinct().sorted())
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "users/$activeUid/rewards_evidence_${claimType.wireValue}")
            Result.failure(e)
        }
    }

    private suspend fun isSeriesDocumentPublishedInFirestore(
        db: FirebaseFirestore,
        seriesId: String,
        serverNowMs: Long
    ): Boolean {
        val snap = db.collection("series").document(seriesId).get().await()
        if (!snap.exists()) return false
        val data = snap.data ?: return false
        return (data["publicCatalogEligible"] as? Boolean) == true &&
            (data["isPublished"] as? Boolean) == true &&
            (data["publicationStatus"] as? String)?.trim() == "published" &&
            (readIntegralLongExact(data["publishedEpisodesCount"]) ?: 0L) >= 1L &&
            (readIntegralLongExact(data["publishedToAudienceEpisodesCount"]) ?: -1L) ==
                (readIntegralLongExact(data["publishedEpisodesCount"]) ?: 0L) &&
            (readIntegralLongExact(data["rightsExpireAtEpochMs"]) ?: 0L) > serverNowMs
    }

    private suspend fun fetchPublishedEpisodeDataFromFirestore(
        db: FirebaseFirestore,
        seriesId: String,
        episodeId: String
    ): Map<String, Any?>? {
        val snap = db.collection("series")
            .document(seriesId)
            .collection("episodes")
            .document(episodeId)
            .get()
            .await()
        if (!snap.exists()) return null
        val data = snap.data ?: return null
        if ((data["isPublished"] as? Boolean) != true || (data["seriesIsPublished"] as? Boolean) != true) {
            return null
        }
        val docSeriesId = (data["seriesId"] as? String)?.trim()
        if (docSeriesId != null && docSeriesId != seriesId) return null
        val docEpisodeId = ((data["episodeId"] as? String) ?: (data["id"] as? String))?.trim()
        if (docEpisodeId != null && docEpisodeId != episodeId) return null
        return data
    }

    private suspend fun isLockedEpisodeAuthorizedByReceiptAndLedgerInFirestore(
        db: FirebaseFirestore,
        uid: String,
        seriesId: String,
        episodeId: String,
        expectedPointsCost: Long,
        watchHistoryUpdatedAtEpochMs: Long
    ): Boolean {
        val expectedRedemptionId = try {
            buildEpisodeUnlockRedemptionId(uid, seriesId, episodeId)
        } catch (_: Exception) {
            return false
        }
        val expectedLedgerEntryId = try {
            buildEpisodeUnlockLedgerEntryId(uid, seriesId, episodeId)
        } catch (_: Exception) {
            return false
        }
        return try {
            val redemptionSnap = db.collection("reward_redemptions")
                .whereEqualTo("uid", uid)
                .whereEqualTo(FieldPath.documentId(), expectedRedemptionId)
                .limit(1)
                .get()
                .await()
            val redemptionDoc = redemptionSnap.documents.firstOrNull { it.id == expectedRedemptionId }
                ?: return false
            val parsedReceipt = validateAndParseEpisodeUnlockReceiptForTarget(
                docId = redemptionDoc.id,
                expectedUid = uid,
                expectedSeriesId = seriesId,
                expectedEpisodeId = episodeId,
                data = redemptionDoc.data,
                expectedPointsCost = expectedPointsCost.toInt()
            ).getOrElse { return false }
            if (parsedReceipt.createdAtEpochMs > watchHistoryUpdatedAtEpochMs) return false

            val ledgerSnap = db.collection("reward_ledger")
                .whereEqualTo("uid", uid)
                .whereEqualTo(FieldPath.documentId(), expectedLedgerEntryId)
                .limit(1)
                .get()
                .await()
            val ledgerDoc = ledgerSnap.documents.firstOrNull { it.id == expectedLedgerEntryId }
                ?: return false
            isEpisodeUnlockLedgerDocValidForTarget(
                expectedLedgerEntryId = expectedLedgerEntryId,
                expectedRedemptionId = expectedRedemptionId,
                expectedUid = uid,
                expectedPointsCost = expectedPointsCost,
                expectedCreatedAtEpochMs = parsedReceipt.createdAtEpochMs,
                expectedCreatedAt = parsedReceipt.createdAt,
                ledgerData = ledgerDoc.data
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun isEpisodeDocumentPublishedInFirestore(
        db: FirebaseFirestore,
        seriesId: String,
        episodeId: String
    ): Boolean {
        val snap = db.collection("series")
            .document(seriesId)
            .collection("episodes")
            .document(episodeId)
            .get()
            .await()
        if (!snap.exists()) return false
        val data = snap.data ?: return false
        return (data["isPublished"] as? Boolean) == true &&
            (data["seriesIsPublished"] as? Boolean) == true
    }

    private fun computeNextWalletStateForClaim(
        uid: String,
        claimId: String,
        claimType: RewardClaimType,
        serverUtcDayIndex: Long,
        nowEpochMs: Long,
        beforeWallet: RewardWalletState?
    ): Result<RewardWalletState> {
        val delta = claimType.pointsAwarded
        if (beforeWallet == null || !beforeWallet.existsInCloud) {
            // Initial wallet creation (`isInitialWalletStateForClaim`)
            val initialWallet = RewardWalletState(
                uid = uid,
                freePointsBalance = delta,
                lifetimeEarnedFreePoints = delta,
                lifetimeSpentFreePoints = 0,
                purchasedCoinsBalance = 0,
                lastDailyClaimDayIndex = if (claimType == RewardClaimType.DAILY_CHECKIN) serverUtcDayIndex else -1L,
                dailyStreakCount = if (claimType == RewardClaimType.DAILY_CHECKIN) 1 else 0,
                claimedWatch3Mission = claimType == RewardClaimType.MISSION_WATCH_3,
                claimedFav2Mission = claimType == RewardClaimType.MISSION_FAV_2,
                claimedLike2Mission = claimType == RewardClaimType.MISSION_LIKE_2,
                lastClaimId = claimId,
                lastClaimPointsDelta = delta,
                updatedAtEpochMs = nowEpochMs,
                existsInCloud = true
            )
            return Result.success(initialWallet)
        }

        // Wallet update (`isValidRewardWalletUpdate`)
        if (nowEpochMs < beforeWallet.updatedAtEpochMs) {
            return Result.failure(
                IllegalStateException("PERMISSION_DENIED: طابع التحديث الزمني للمحفظة أقدم من آخر تحديث مسجل")
            )
        }

        return when (claimType) {
            RewardClaimType.DAILY_CHECKIN -> {
                if (serverUtcDayIndex <= beforeWallet.lastDailyClaimDayIndex) {
                    return Result.failure(
                        IllegalStateException("ALREADY_CLAIMED: تم استلام مكافأة التسجيل اليومي لهذا اليوم مسبقاً")
                    )
                }
                val nextStreak = if (
                    beforeWallet.lastDailyClaimDayIndex >= 0L &&
                    serverUtcDayIndex == beforeWallet.lastDailyClaimDayIndex + 1L
                ) {
                    beforeWallet.dailyStreakCount + 1
                } else {
                    1
                }
                Result.success(
                    beforeWallet.copy(
                        freePointsBalance = beforeWallet.freePointsBalance + delta,
                        lifetimeEarnedFreePoints = beforeWallet.lifetimeEarnedFreePoints + delta,
                        // Strictly preserves lifetimeSpentFreePoints, purchasedCoinsBalance, and mission flags
                        lastDailyClaimDayIndex = serverUtcDayIndex,
                        dailyStreakCount = nextStreak,
                        lastClaimId = claimId,
                        lastClaimPointsDelta = delta,
                        updatedAtEpochMs = nowEpochMs,
                        existsInCloud = true
                    )
                )
            }
            RewardClaimType.MISSION_WATCH_3 -> {
                if (beforeWallet.claimedWatch3Mission) {
                    return Result.failure(
                        IllegalStateException("ALREADY_CLAIMED: تم استلام مكافأة مهمة مشاهدة 3 حلقات مسبقاً")
                    )
                }
                Result.success(
                    beforeWallet.copy(
                        freePointsBalance = beforeWallet.freePointsBalance + delta,
                        lifetimeEarnedFreePoints = beforeWallet.lifetimeEarnedFreePoints + delta,
                        claimedWatch3Mission = true,
                        lastClaimId = claimId,
                        lastClaimPointsDelta = delta,
                        updatedAtEpochMs = nowEpochMs,
                        existsInCloud = true
                    )
                )
            }
            RewardClaimType.MISSION_FAV_2 -> {
                if (beforeWallet.claimedFav2Mission) {
                    return Result.failure(
                        IllegalStateException("ALREADY_CLAIMED: تم استلام مكافأة مهمة إضافة مسلسلين للمفضلة مسبقاً")
                    )
                }
                Result.success(
                    beforeWallet.copy(
                        freePointsBalance = beforeWallet.freePointsBalance + delta,
                        lifetimeEarnedFreePoints = beforeWallet.lifetimeEarnedFreePoints + delta,
                        claimedFav2Mission = true,
                        lastClaimId = claimId,
                        lastClaimPointsDelta = delta,
                        updatedAtEpochMs = nowEpochMs,
                        existsInCloud = true
                    )
                )
            }
            RewardClaimType.MISSION_LIKE_2 -> {
                if (beforeWallet.claimedLike2Mission) {
                    return Result.failure(
                        IllegalStateException("ALREADY_CLAIMED: تم استلام مكافأة مهمة الإعجاب بحلقتين مسبقاً")
                    )
                }
                Result.success(
                    beforeWallet.copy(
                        freePointsBalance = beforeWallet.freePointsBalance + delta,
                        lifetimeEarnedFreePoints = beforeWallet.lifetimeEarnedFreePoints + delta,
                        claimedLike2Mission = true,
                        lastClaimId = claimId,
                        lastClaimPointsDelta = delta,
                        updatedAtEpochMs = nowEpochMs,
                        existsInCloud = true
                    )
                )
            }
        }
    }

    /**
     * Performs a read-only authenticated health check against the deployed Cloud Function.
     * The server callable does not access Firestore or modify reward/account state.
     */
    suspend fun checkCloudFunctionsHealth(): Result<Map<String, Any?>> {
        val activeUid = resolveActiveAuthUid()
        if (activeUid.isNullOrBlank() || activeUid == "local_device") {
            return Result.failure(SecurityException("UNAUTHENTICATED: يجب تسجيل الدخول للتحقق من اتصال الخادم."))
        }
        val fn = functionsOrNull
            ?: return Result.failure(IllegalStateException("UNAVAILABLE: خدمة Firebase Cloud Functions غير متاحة"))
        return try {
            val callableResult = fn.getHttpsCallable("healthCheck").call(emptyMap<String, Any>()).await()
            @Suppress("UNCHECKED_CAST")
            val response = callableResult.getData() as? Map<String, Any?>
                ?: throw IllegalStateException("INTERNAL: استجابة healthCheck غير صالحة")
            val status = (response["status"] as? String)?.trim()
            val returnedUid = (response["uid"] as? String)?.trim()
            val region = (response["region"] as? String)?.trim()
            if (status != "OK" || returnedUid != activeUid || region != CALLABLE_FUNCTIONS_REGION) {
                throw SecurityException("PERMISSION_DENIED: استجابة فحص اتصال الخادم غير متطابقة.")
            }
            Result.success(response)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Phase 2H — Invokes the official Firebase Cloud Functions v2 Callable `claimDailyCheckIn`.
     *
     * Key Invariants:
     * 1. Never performs any direct client-side Firestore write to `/reward_wallets`, `/reward_claims`, or `/reward_ledger`.
     * 2. Relies exclusively on Firebase Authentication token context (`request.auth.uid` on the server);
     *    never sends a client-supplied `uid` as trusted identity in the callable request payload.
     * 3. Handles both `CLAIMED` and `ALREADY_CLAIMED` outcomes from the server (`ALREADY_CLAIMED` is a valid
     *    idempotent server outcome, not an unexpected technical crash).
     * 4. After the Callable Function succeeds (`CLAIMED` or `ALREADY_CLAIMED`), re-reads `/reward_wallets/{uid}`
     *    from Firestore (or merges the verified server result with existing wallet fields) so `purchasedCoinsBalance`
     *    and all mission flags remain strictly preserved.
     * 5. Never grants local points or creates a fallback wallet on network or function failure.
     */
    private suspend fun ensureValidFirebaseIdTokenForCallable(
        currentUser: FirebaseUser?,
        forceRefresh: Boolean
    ): Boolean {
        if (currentUser == null || isRobolectricWithoutEmulatorEnv) return false
        val firstAttempt = runCatching { currentUser.getIdToken(forceRefresh).await() }.getOrNull()
        if (!firstAttempt?.token.isNullOrBlank()) {
            if (forceRefresh) {
                callableIdTokenForceRefreshCounter.incrementAndGet()
            }
            return true
        }
        if (forceRefresh) {
            return false
        }
        val forcedAttempt = runCatching { currentUser.getIdToken(true).await() }.getOrNull()
        val refreshed = !forcedAttempt?.token.isNullOrBlank()
        if (refreshed) {
            callableIdTokenForceRefreshCounter.incrementAndGet()
        }
        return refreshed
    }

    private suspend fun executeFirebaseHttpsCallableWithAuthRetry(
        callableName: String,
        claimTypeWireValue: String,
        activeUid: String,
        currentUser: FirebaseUser?,
        requestPayload: Map<String, Any?>,
        mapInvalidArgument: Boolean
    ): Result<Map<String, Any?>> {
        val fn = functionsOrNull
            ?: return Result.failure(IllegalStateException("UNAVAILABLE: خدمة Firebase Cloud Functions غير متاحة"))

        ensureValidFirebaseIdTokenForCallable(currentUser = currentUser, forceRefresh = false)

        suspend fun invokeOnce(attempt: Int): Result<Map<String, Any?>> {
            return try {
                val httpsCallable = fn.getHttpsCallable(callableName)
                val callableResult = httpsCallable.call(requestPayload).await()
                @Suppress("UNCHECKED_CAST")
                val dataMap = (callableResult.getData() as? Map<String, Any?>)
                    ?: throw IllegalStateException("INTERNAL: استجابة غير صالحة من الدالة السحابية $callableName")
                Result.success(dataMap)
            } catch (e: CancellationException) {
                throw e
            } catch (e: FirebaseFunctionsException) {
                val detailsSuffix = e.details?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                    ?.let { " | details=$it" }.orEmpty()
                val mappedMsg = "${e.code.name}: ${e.message ?: "فشل استدعاء الدالة السحابية $callableName"}$detailsSuffix"
                val mappedEx: Exception = when (e.code.name) {
                    "UNAUTHENTICATED",
                    "PERMISSION_DENIED" -> SecurityException(mappedMsg, e)
                    "INVALID_ARGUMENT" -> if (mapInvalidArgument) IllegalArgumentException(mappedMsg, e) else IllegalStateException(mappedMsg, e)
                    else -> IllegalStateException(mappedMsg, e)
                }
                if (attempt == 1 && e.code == FirebaseFunctionsException.Code.UNAUTHENTICATED && currentUser != null) {
                    recordSanitizedRewardStageDiagnostic(
                        stage = "CALLABLE_AUTH_REFRESH",
                        attempt = 1,
                        claimTypeWireValue = claimTypeWireValue,
                        errorCode = "UNAUTHENTICATED",
                        rawErrorMessage = mappedMsg,
                        activeUid = activeUid
                    )
                    val refreshed = ensureValidFirebaseIdTokenForCallable(
                        currentUser = currentUser,
                        forceRefresh = true
                    )
                    if (refreshed) {
                        return invokeOnce(attempt = 2)
                    }
                }
                Result.failure(mappedEx)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

        return invokeOnce(attempt = 1)
    }

    suspend fun invokeClaimDailyCheckInCallable(): Result<DailyCheckInCallableOutcome> {
        val activeUid = resolveActiveAuthUid()
        if (activeUid.isNullOrBlank() || activeUid == "local_device") {
            val unauthErr = SecurityException("UNAUTHENTICATED: يجب تسجيل الدخول بحساب موثق للمطالبة بمكافأة الحضور اليومي.")
            recordSanitizedRewardStageDiagnostic(
                stage = "CALLABLE_AUTH",
                attempt = 1,
                claimTypeWireValue = RewardClaimType.DAILY_CHECKIN.wireValue,
                errorCode = "UNAUTHENTICATED",
                rawErrorMessage = unauthErr.message.orEmpty(),
                activeUid = activeUid
            )
            return Result.failure(unauthErr)
        }

        val currentUser = authOrNull?.currentUser

        // Client payload sends zero UID or identity fields — identity comes strictly from Firebase Auth token
        val requestPayload: Map<String, Any?> = emptyMap()
        lastDailyCheckInCallablePayloadForTest = requestPayload
        dailyCheckInCallableInvocationsCounter.incrementAndGet()

        val rawResponseMapResult: Result<Map<String, Any?>> = if (isRobolectricWithoutEmulatorEnv) {
            val delayMs = simulatedRewardClaimOperationDelayMsForTest
            if (delayMs > 0L) {
                kotlinx.coroutines.delay(delayMs)
            }
            val customProvider = customClaimDailyCheckInCallableProviderForTest
            if (customProvider != null) {
                val firstTry = runCatching { customProvider(requestPayload) }
                val firstErr = firstTry.exceptionOrNull()
                val refreshHook = customCallableTokenForceRefreshHookForTest
                if (firstTry.isFailure &&
                    firstErr is SecurityException &&
                    firstErr.message.orEmpty().contains("UNAUTHENTICATED", ignoreCase = true) &&
                    refreshHook != null
                ) {
                    val refreshed = runCatching { refreshHook(activeUid) }.getOrDefault(false)
                    if (refreshed) {
                        callableIdTokenForceRefreshCounter.incrementAndGet()
                        runCatching { customProvider(requestPayload) }
                    } else {
                        firstTry
                    }
                } else {
                    firstTry
                }
            } else {
                val serverNowMs = resolveEstimatedServerNowMs().coerceAtLeast(1L)
                simulateServerClaimDailyCheckInCallableInMemory(activeUid, serverNowMs)
            }
        } else {
            executeFirebaseHttpsCallableWithAuthRetry(
                callableName = CLAIM_DAILY_CHECK_IN_CALLABLE_NAME,
                claimTypeWireValue = RewardClaimType.DAILY_CHECKIN.wireValue,
                activeUid = activeUid,
                currentUser = currentUser,
                requestPayload = requestPayload,
                mapInvalidArgument = false
            )
        }

        if (rawResponseMapResult.isFailure) {
            val err = rawResponseMapResult.exceptionOrNull()
                ?: IllegalStateException("INTERNAL: تعذر إتمام استدعاء claimDailyCheckIn")
            recordSanitizedRewardStageDiagnostic(
                stage = "CALLABLE_INVOKE",
                attempt = 1,
                claimTypeWireValue = RewardClaimType.DAILY_CHECKIN.wireValue,
                errorCode = resolveRewardDiagnosticErrorCode(err),
                rawErrorMessage = err.message.orEmpty(),
                activeUid = activeUid
            )
            return Result.failure(err)
        }

        val responseMap = rawResponseMapResult.getOrThrow()
        val parsedOutcomeRes = parseAndSyncDailyCheckInCallableOutcome(
            expectedUid = activeUid,
            responseMap = responseMap
        )
        if (parsedOutcomeRes.isFailure) {
            val parseErr = parsedOutcomeRes.exceptionOrNull()!!
            recordSanitizedRewardStageDiagnostic(
                stage = "CALLABLE_RESPONSE_PARSE",
                attempt = 1,
                claimTypeWireValue = RewardClaimType.DAILY_CHECKIN.wireValue,
                errorCode = resolveRewardDiagnosticErrorCode(parseErr),
                rawErrorMessage = parseErr.message.orEmpty(),
                activeUid = activeUid
            )
        }
        return parsedOutcomeRes
    }

    private suspend fun parseAndSyncDailyCheckInCallableOutcome(
        expectedUid: String,
        responseMap: Map<String, Any?>
    ): Result<DailyCheckInCallableOutcome> {
        val statusWire = (responseMap["status"] as? String)?.trim()
        val status = DailyCheckInCallableStatus.fromWireValue(statusWire)
            ?: return Result.failure(
                IllegalStateException("INTERNAL: حالة استجابة الدالة السحابية غير معروفة ($statusWire)")
            )
        val returnedUid = (responseMap["uid"] as? String)?.trim().orEmpty()
        if (returnedUid.isEmpty() || returnedUid != expectedUid) {
            return Result.failure(
                SecurityException("PERMISSION_DENIED: معرف المستخدم في استجابة الدالة السحابية لا يطابق المستخدم المصادق")
            )
        }
        val alreadyClaimed = (responseMap["alreadyClaimed"] as? Boolean)
            ?: (status == DailyCheckInCallableStatus.ALREADY_CLAIMED)
        val claimId = (responseMap["claimId"] as? String)?.trim().orEmpty()
        val ledgerEntryId = (responseMap["ledgerEntryId"] as? String)?.trim().orEmpty()
        val dayIndex = readIntegralLongExact(responseMap["dayIndex"])
            ?: return Result.failure(IllegalStateException("INTERNAL: حقل dayIndex مفقود في استجابة الدالة السحابية"))
        val pointsAwarded = (readIntegralLongExact(responseMap["pointsAwarded"]) ?: 0L).toInt()
        val freePointsBalance = (readIntegralLongExact(responseMap["freePointsBalance"])
            ?: return Result.failure(IllegalStateException("INTERNAL: حقل freePointsBalance مفقود في استجابة الدالة السحابية"))).toInt()
        val lifetimeEarnedFreePoints = (readIntegralLongExact(responseMap["lifetimeEarnedFreePoints"])
            ?: freePointsBalance.toLong()).toInt()
        val lifetimeSpentFreePoints = (readIntegralLongExact(responseMap["lifetimeSpentFreePoints"])
            ?: (lifetimeEarnedFreePoints - freePointsBalance).coerceAtLeast(0).toLong()).toInt()
        val purchasedCoinsBalance = (readIntegralLongExact(responseMap["purchasedCoinsBalance"]) ?: 0L).toInt()
        val dailyStreakCount = (readIntegralLongExact(responseMap["dailyStreakCount"]) ?: 1L).toInt()
        val lastDailyClaimDayIndex = readIntegralLongExact(responseMap["lastDailyClaimDayIndex"]) ?: dayIndex
        val serverTimestampIso = (responseMap["serverTimestampIso"] as? String)?.trim().orEmpty()
        val serverEpochMs = readIntegralLongExact(responseMap["serverEpochMs"]) ?: resolveEstimatedServerNowMs()

        // Re-read `/reward_wallets/{uid}` from Firestore to obtain the complete authoritative wallet document
        // (preserving mission flags, purchasedCoinsBalance, and all 13 fields without writing from client).
        val walletReadResult = fetchRewardWalletFromFirestore()
        if (walletReadResult.isFailure) {
            return Result.failure(
                walletReadResult.exceptionOrNull()
                    ?: IllegalStateException("UNAVAILABLE: تعذر إعادة قراءة محفظة المكافآت بعد نجاح الدالة السحابية")
            )
        }
        val fetchedWallet = walletReadResult.getOrNull()
        val authoritativeWallet = fetchedWallet ?: RewardWalletState(
            uid = expectedUid,
            freePointsBalance = freePointsBalance,
            lifetimeEarnedFreePoints = lifetimeEarnedFreePoints,
            lifetimeSpentFreePoints = lifetimeSpentFreePoints,
            purchasedCoinsBalance = purchasedCoinsBalance,
            lastDailyClaimDayIndex = lastDailyClaimDayIndex,
            dailyStreakCount = dailyStreakCount,
            claimedWatch3Mission = false,
            claimedFav2Mission = false,
            claimedLike2Mission = false,
            lastClaimId = claimId,
            lastClaimPointsDelta = if (pointsAwarded > 0) pointsAwarded else RewardClaimType.DAILY_CHECKIN.pointsAwarded,
            updatedAtEpochMs = serverEpochMs,
            existsInCloud = true
        )

        return Result.success(
            DailyCheckInCallableOutcome(
                status = status,
                alreadyClaimed = alreadyClaimed,
                uid = expectedUid,
                claimId = claimId,
                ledgerEntryId = ledgerEntryId,
                dayIndex = dayIndex,
                pointsAwarded = pointsAwarded,
                freePointsBalance = authoritativeWallet.freePointsBalance,
                lifetimeEarnedFreePoints = authoritativeWallet.lifetimeEarnedFreePoints,
                lifetimeSpentFreePoints = authoritativeWallet.lifetimeSpentFreePoints,
                purchasedCoinsBalance = authoritativeWallet.purchasedCoinsBalance,
                dailyStreakCount = authoritativeWallet.dailyStreakCount,
                lastDailyClaimDayIndex = authoritativeWallet.lastDailyClaimDayIndex,
                serverTimestampIso = serverTimestampIso,
                serverEpochMs = serverEpochMs,
                syncedWallet = authoritativeWallet
            )
        )
    }

    /**
     * Simulates the server-side `claimDailyCheckIn` Cloud Function execution during local JVM/Robolectric
     * tests (mirroring `functions/src/index.ts` + `rewardLedger.ts` semantics, including Fail-Closed
     * `/reward_config/global` checks when seeded, suspension checks, idempotency returning `ALREADY_CLAIMED`,
     * atomic server-side wallet/claim/ledger persistence, and strict preservation of `purchasedCoinsBalance`).
     */
    private fun simulateServerClaimDailyCheckInCallableInMemory(
        authenticatedUid: String,
        serverNowMs: Long
    ): Result<Map<String, Any?>> = synchronized(inMemoryFirestoreLock) {
        simulatedDailyCheckInCallableFailureForTest?.let { simErr ->
            return@synchronized Result.failure(simErr)
        }
        if (isInMemoryUserSuspendedLocked(authenticatedUid)) {
            return@synchronized Result.failure(
                SecurityException("PERMISSION_DENIED: USER_SUSPENDED: الحساب موقوف ولا يمكنه المطالبة بالمكافآت.")
            )
        }

        // Check /reward_config/global when explicitly configured in test environment (Fail-Closed when present and disabled)
        val rewardConfigDoc = inMemoryRewardGlobalConfigDoc
        if (rewardConfigDoc != null) {
            val enabledVal = rewardConfigDoc["rewardsSystemEnabled"]
            if (enabledVal !== java.lang.Boolean.TRUE) {
                return@synchronized Result.failure(
                    IllegalStateException("FAILED_PRECONDITION: REWARDS_DISABLED: نظام المكافآت معطّل حالياً.")
                )
            }
        }
        val configuredDailyPoints = ((rewardConfigDoc?.get("dailyCheckInBasePoints") as? Number)?.toLong()
            ?: RewardClaimType.DAILY_CHECKIN.pointsAwarded.toLong()).toInt()
        val configuredMaxBalance = ((rewardConfigDoc?.get("maxFreePointsBalance") as? Number)?.toLong()
            ?: 1_000_000L).toInt()

        val serverUtcDayIndex = serverNowMs / 86_400_000L
        val deterministicClaimId = RewardClaimType.DAILY_CHECKIN.expectedClaimId(authenticatedUid, serverUtcDayIndex)
        val deterministicLedgerId = "ledger_daily_${authenticatedUid}_$serverUtcDayIndex"

        val existingWalletMap = inMemoryRewardWalletsDocs[authenticatedUid]
        val beforeWallet = if (existingWalletMap != null) {
            parseRewardWalletStateFromMap(authenticatedUid, existingWalletMap)
                ?: return@synchronized Result.failure(
                    IllegalStateException("INTERNAL: وثيقة محفظة المكافآت الحالية في Firestore غير صالحة")
                )
        } else {
            null
        }

        val existingClaimMap = inMemoryRewardClaimsDocs[deterministicClaimId]
        val alreadyClaimedToday = existingClaimMap != null ||
            (beforeWallet != null && beforeWallet.lastDailyClaimDayIndex >= serverUtcDayIndex)

        if (alreadyClaimedToday) {
            val currentWallet = beforeWallet ?: RewardWalletState(
                uid = authenticatedUid,
                existsInCloud = false
            )
            return@synchronized Result.success(
                mapOf(
                    "status" to DailyCheckInCallableStatus.ALREADY_CLAIMED.wireValue,
                    "alreadyClaimed" to true,
                    "uid" to authenticatedUid,
                    "claimId" to deterministicClaimId,
                    "ledgerEntryId" to deterministicLedgerId,
                    "dayIndex" to serverUtcDayIndex,
                    "pointsAwarded" to 0L,
                    "freePointsBalance" to currentWallet.freePointsBalance.toLong(),
                    "lifetimeEarnedFreePoints" to currentWallet.lifetimeEarnedFreePoints.toLong(),
                    "lifetimeSpentFreePoints" to currentWallet.lifetimeSpentFreePoints.toLong(),
                    "purchasedCoinsBalance" to currentWallet.purchasedCoinsBalance.toLong(),
                    "dailyStreakCount" to currentWallet.dailyStreakCount.toLong(),
                    "lastDailyClaimDayIndex" to currentWallet.lastDailyClaimDayIndex,
                    "serverTimestampIso" to java.time.Instant.ofEpochMilli(serverNowMs).toString(),
                    "serverEpochMs" to serverNowMs
                )
            )
        }

        val effectiveNowMs = maxOf(serverNowMs, beforeWallet?.updatedAtEpochMs ?: 0L)
        val balanceBefore = beforeWallet?.freePointsBalance ?: 0
        val balanceAfter = balanceBefore + configuredDailyPoints
        if (balanceAfter > configuredMaxBalance) {
            return@synchronized Result.failure(
                IllegalStateException("RESOURCE_EXHAUSTED: MAX_BALANCE_EXCEEDED: تجاوز الحد الأقصى لرصيد النقاط المجانية ($configuredMaxBalance)")
            )
        }

        val nextStreak = if (
            beforeWallet != null &&
            beforeWallet.lastDailyClaimDayIndex >= 0L &&
            serverUtcDayIndex == beforeWallet.lastDailyClaimDayIndex + 1L
        ) {
            (beforeWallet.dailyStreakCount + 1).coerceAtMost(36_500)
        } else {
            1
        }

        val afterWallet = if (beforeWallet == null || !beforeWallet.existsInCloud) {
            RewardWalletState(
                uid = authenticatedUid,
                freePointsBalance = configuredDailyPoints,
                lifetimeEarnedFreePoints = configuredDailyPoints,
                lifetimeSpentFreePoints = 0,
                purchasedCoinsBalance = 0,
                lastDailyClaimDayIndex = serverUtcDayIndex,
                dailyStreakCount = 1,
                claimedWatch3Mission = false,
                claimedFav2Mission = false,
                claimedLike2Mission = false,
                lastClaimId = deterministicClaimId,
                lastClaimPointsDelta = configuredDailyPoints,
                updatedAtEpochMs = effectiveNowMs,
                existsInCloud = true
            )
        } else {
            beforeWallet.copy(
                freePointsBalance = balanceAfter,
                lifetimeEarnedFreePoints = beforeWallet.lifetimeEarnedFreePoints + configuredDailyPoints,
                // Strictly preserves lifetimeSpentFreePoints, purchasedCoinsBalance, and mission flags
                lastDailyClaimDayIndex = serverUtcDayIndex,
                dailyStreakCount = nextStreak,
                lastClaimId = deterministicClaimId,
                lastClaimPointsDelta = configuredDailyPoints,
                updatedAtEpochMs = effectiveNowMs,
                existsInCloud = true
            )
        }

        val claimRecord = RewardClaimRecord(
            claimId = deterministicClaimId,
            uid = authenticatedUid,
            claimType = RewardClaimType.DAILY_CHECKIN,
            pointsAwarded = configuredDailyPoints,
            dayIndex = serverUtcDayIndex,
            evidenceIds = emptyList(),
            walletBalanceAfter = afterWallet.freePointsBalance,
            claimedAtEpochMs = effectiveNowMs
        )

        val walletPayload = rewardWalletStateToFirestoreMap(afterWallet)
        val claimPayload = rewardClaimRecordToFirestoreMap(claimRecord)
        val ledgerPayload = mapOf(
            "entryId" to deterministicLedgerId,
            "uid" to authenticatedUid,
            "txType" to "CREDIT_DAILY",
            "reason" to "مكافأة التسجيل اليومي (اليوم رقم $serverUtcDayIndex — سلسلة الحضور: $nextStreak)",
            "claimType" to RewardClaimType.DAILY_CHECKIN.wireValue,
            "referenceId" to deterministicClaimId,
            "pointsDelta" to configuredDailyPoints.toLong(),
            "balanceBefore" to balanceBefore.toLong(),
            "balanceAfter" to afterWallet.freePointsBalance.toLong(),
            "dayIndex" to serverUtcDayIndex,
            "streakAfterClaim" to nextStreak.toLong(),
            "createdAt" to java.time.Instant.ofEpochMilli(effectiveNowMs).toString(),
            "createdAtEpochMs" to effectiveNowMs
        )

        val walletValidation = validateRewardWalletDocAgainstRules(authenticatedUid, walletPayload)
        if (walletValidation.isFailure) {
            return@synchronized Result.failure(walletValidation.exceptionOrNull()!!)
        }
        val claimValidation = validateRewardClaimDocAgainstRules(
            expectedClaimId = deterministicClaimId,
            expectedUserId = authenticatedUid,
            expectedDayIndex = serverUtcDayIndex,
            data = claimPayload
        )
        if (claimValidation.isFailure) {
            return@synchronized Result.failure(claimValidation.exceptionOrNull()!!)
        }

        simulatedRewardClaimCommitInterceptorForTest?.invoke()?.let { simCommitErr ->
            return@synchronized Result.failure(simCommitErr)
        }
        simulatedRewardWalletWriteFailureForTest?.let { simWalletErr ->
            return@synchronized Result.failure(simWalletErr)
        }
        simulatedRewardClaimWriteFailureForTest?.let { simClaimErr ->
            return@synchronized Result.failure(simClaimErr)
        }

        // Server-side authoritative transaction persistence in emulator store (not a client direct write)
        inMemoryRewardWalletsDocs[authenticatedUid] = walletPayload
        inMemoryRewardClaimsDocs[deterministicClaimId] = claimPayload
        inMemoryRewardLedgerDocs[deterministicLedgerId] = ledgerPayload

        Result.success(
            mapOf(
                "status" to DailyCheckInCallableStatus.CLAIMED.wireValue,
                "alreadyClaimed" to false,
                "uid" to authenticatedUid,
                "claimId" to deterministicClaimId,
                "ledgerEntryId" to deterministicLedgerId,
                "dayIndex" to serverUtcDayIndex,
                "pointsAwarded" to configuredDailyPoints.toLong(),
                "freePointsBalance" to afterWallet.freePointsBalance.toLong(),
                "lifetimeEarnedFreePoints" to afterWallet.lifetimeEarnedFreePoints.toLong(),
                "lifetimeSpentFreePoints" to afterWallet.lifetimeSpentFreePoints.toLong(),
                "purchasedCoinsBalance" to afterWallet.purchasedCoinsBalance.toLong(),
                "dailyStreakCount" to afterWallet.dailyStreakCount.toLong(),
                "lastDailyClaimDayIndex" to afterWallet.lastDailyClaimDayIndex,
                "serverTimestampIso" to java.time.Instant.ofEpochMilli(effectiveNowMs).toString(),
                "serverEpochMs" to effectiveNowMs
            )
        )
    }

    /**
     * Phase 2I-2 — Invokes the official Firebase Cloud Functions v2 Callable `claimMissionReward`
     * in region `us-central1` (`FirebaseFunctions.getInstance("us-central1").getHttpsCallable("claimMissionReward")`).
     *
     * Key Invariants:
     * 1. Supports strictly the 3 migrated mission types: `MISSION_WATCH_3`, `MISSION_FAV_2`, `MISSION_LIKE_2`.
     * 2. Sends ONLY `mapOf("missionType" to missionType.wireValue)` in the callable request payload.
     *    Never sends `uid`, `evidenceIds`, `pointsAwarded`, wallet balances, `claimId`, or `ledgerEntryId`.
     * 3. Handles both `CLAIMED` and `ALREADY_CLAIMED` outcomes from the server (`ALREADY_CLAIMED` is a valid
     *    idempotent server outcome with `pointsAwarded == 0`, not a technical failure).
     * 4. After the Callable Function succeeds, re-reads `/reward_wallets/{uid}` from Firestore (or syncs
     *    the verified server wallet state) so `purchasedCoinsBalance` and all mission flags remain strictly preserved.
     * 5. Never grants local points or performs direct client Firestore writes to `reward_wallets`, `reward_claims`,
     *    `reward_ledger`, or `reward_progress`.
     */
    suspend fun invokeClaimMissionRewardCallable(
        missionType: RewardClaimType
    ): Result<MissionRewardCallableOutcome> {
        val activeUid = resolveActiveAuthUid()
        if (activeUid.isNullOrBlank() || activeUid == "local_device") {
            val unauthErr = SecurityException("UNAUTHENTICATED: يجب تسجيل الدخول بحساب موثق للمطالبة بمكافأة المهمة.")
            recordSanitizedRewardStageDiagnostic(
                stage = "CALLABLE_AUTH",
                attempt = 1,
                claimTypeWireValue = missionType.wireValue,
                errorCode = "UNAUTHENTICATED",
                rawErrorMessage = unauthErr.message.orEmpty(),
                activeUid = activeUid
            )
            return Result.failure(unauthErr)
        }

        if (missionType !in MIGRATED_MISSION_CALLABLE_CLAIM_TYPES) {
            val invalidArgErr = IllegalArgumentException(
                "INVALID_ARGUMENT: INVALID_MISSION_TYPE: نوع المهمة المطلوب غير مدعوم في claimMissionReward (${missionType.wireValue})."
            )
            recordSanitizedRewardStageDiagnostic(
                stage = "CALLABLE_ARG",
                attempt = 1,
                claimTypeWireValue = missionType.wireValue,
                errorCode = "INVALID_ARGUMENT",
                rawErrorMessage = invalidArgErr.message.orEmpty(),
                activeUid = activeUid
            )
            return Result.failure(invalidArgErr)
        }

        val currentUser = authOrNull?.currentUser

        // Client payload sends ONLY missionType — never uid, evidenceIds, pointsAwarded, balances, claimId, or ledgerEntryId
        val requestPayload: Map<String, Any?> = mapOf(
            "missionType" to missionType.wireValue
        )
        lastMissionRewardCallablePayloadForTest = requestPayload
        missionRewardCallablePayloadsHistory.add(requestPayload)
        missionRewardCallableInvocationsCounter.incrementAndGet()

        val rawResponseMapResult: Result<Map<String, Any?>> = if (isRobolectricWithoutEmulatorEnv) {
            val delayMs = simulatedRewardClaimOperationDelayMsForTest
            if (delayMs > 0L) {
                kotlinx.coroutines.delay(delayMs)
            }
            val customProvider = customClaimMissionRewardCallableProviderForTest
            if (customProvider != null) {
                val firstTry = runCatching { customProvider(requestPayload) }
                val firstErr = firstTry.exceptionOrNull()
                val refreshHook = customCallableTokenForceRefreshHookForTest
                if (firstTry.isFailure &&
                    firstErr is SecurityException &&
                    firstErr.message.orEmpty().contains("UNAUTHENTICATED", ignoreCase = true) &&
                    refreshHook != null
                ) {
                    val refreshed = runCatching { refreshHook(activeUid) }.getOrDefault(false)
                    if (refreshed) {
                        callableIdTokenForceRefreshCounter.incrementAndGet()
                        runCatching { customProvider(requestPayload) }
                    } else {
                        firstTry
                    }
                } else {
                    firstTry
                }
            } else {
                val serverNowMs = resolveEstimatedServerNowMs().coerceAtLeast(1L)
                simulateServerClaimMissionRewardCallableInMemory(
                    authenticatedUid = activeUid,
                    missionType = missionType,
                    serverNowMs = serverNowMs
                )
            }
        } else {
            executeFirebaseHttpsCallableWithAuthRetry(
                callableName = CLAIM_MISSION_REWARD_CALLABLE_NAME,
                claimTypeWireValue = missionType.wireValue,
                activeUid = activeUid,
                currentUser = currentUser,
                requestPayload = requestPayload,
                mapInvalidArgument = true
            )
        }

        if (rawResponseMapResult.isFailure) {
            val err = rawResponseMapResult.exceptionOrNull()
                ?: IllegalStateException("INTERNAL: تعذر إتمام استدعاء claimMissionReward")
            recordSanitizedRewardStageDiagnostic(
                stage = "CALLABLE_INVOKE",
                attempt = 1,
                claimTypeWireValue = missionType.wireValue,
                errorCode = resolveRewardDiagnosticErrorCode(err),
                rawErrorMessage = err.message.orEmpty(),
                activeUid = activeUid
            )
            return Result.failure(err)
        }

        val responseMap = rawResponseMapResult.getOrThrow()
        val parsedOutcomeRes = parseAndSyncMissionRewardCallableOutcome(
            expectedUid = activeUid,
            expectedMissionType = missionType,
            responseMap = responseMap
        )
        if (parsedOutcomeRes.isFailure) {
            val parseErr = parsedOutcomeRes.exceptionOrNull()!!
            recordSanitizedRewardStageDiagnostic(
                stage = "CALLABLE_RESPONSE_PARSE",
                attempt = 1,
                claimTypeWireValue = missionType.wireValue,
                errorCode = resolveRewardDiagnosticErrorCode(parseErr),
                rawErrorMessage = parseErr.message.orEmpty(),
                activeUid = activeUid
            )
        }
        return parsedOutcomeRes
    }

    private suspend fun parseAndSyncMissionRewardCallableOutcome(
        expectedUid: String,
        expectedMissionType: RewardClaimType,
        responseMap: Map<String, Any?>
    ): Result<MissionRewardCallableOutcome> {
        val statusWire = (responseMap["status"] as? String)?.trim()
        val status = DailyCheckInCallableStatus.fromWireValue(statusWire)
            ?: return Result.failure(
                IllegalStateException("INTERNAL: حالة استجابة الدالة السحابية claimMissionReward غير معروفة ($statusWire)")
            )
        val returnedUid = (responseMap["uid"] as? String)?.trim().orEmpty()
        if (returnedUid.isEmpty() || returnedUid != expectedUid) {
            return Result.failure(
                SecurityException("PERMISSION_DENIED: معرف المستخدم في استجابة الدالة السحابية لا يطابق المستخدم المصادق")
            )
        }
        val returnedMissionWire = (responseMap["missionType"] as? String)?.trim()
        val returnedMissionType = RewardClaimType.fromWireValue(returnedMissionWire)
        if (returnedMissionType != expectedMissionType) {
            return Result.failure(
                IllegalStateException("INTERNAL: نوع المهمة في استجابة الدالة السحابية ($returnedMissionWire) لا يطابق المطلوب (${expectedMissionType.wireValue})")
            )
        }

        val alreadyClaimed = (responseMap["alreadyClaimed"] as? Boolean)
            ?: (status == DailyCheckInCallableStatus.ALREADY_CLAIMED)
        val claimId = (responseMap["claimId"] as? String)?.trim().orEmpty()
        val ledgerEntryId = (responseMap["ledgerEntryId"] as? String)?.trim().orEmpty()
        val progressId = (responseMap["progressId"] as? String)?.trim().orEmpty()
        val dayIndex = readIntegralLongExact(responseMap["dayIndex"])
            ?: return Result.failure(IllegalStateException("INTERNAL: حقل dayIndex مفقود في استجابة claimMissionReward"))
        val pointsAwarded = (readIntegralLongExact(responseMap["pointsAwarded"]) ?: 0L).toInt()
        val verifiedEvidenceIds = (responseMap["verifiedEvidenceIds"] as? List<*>)
            ?.mapNotNull { (it as? String)?.trim()?.takeIf { s -> s.isNotEmpty() } }
            .orEmpty()
        val freePointsBalance = (readIntegralLongExact(responseMap["freePointsBalance"])
            ?: return Result.failure(IllegalStateException("INTERNAL: حقل freePointsBalance مفقود في استجابة claimMissionReward"))).toInt()
        val lifetimeEarnedFreePoints = (readIntegralLongExact(responseMap["lifetimeEarnedFreePoints"])
            ?: freePointsBalance.toLong()).toInt()
        val lifetimeSpentFreePoints = (readIntegralLongExact(responseMap["lifetimeSpentFreePoints"])
            ?: (lifetimeEarnedFreePoints - freePointsBalance).coerceAtLeast(0).toLong()).toInt()
        val purchasedCoinsBalance = (readIntegralLongExact(responseMap["purchasedCoinsBalance"]) ?: 0L).toInt()
        val dailyStreakCount = (readIntegralLongExact(responseMap["dailyStreakCount"]) ?: 0L).toInt()
        val lastDailyClaimDayIndex = readIntegralLongExact(responseMap["lastDailyClaimDayIndex"]) ?: -1L
        val claimedWatch3Mission = (responseMap["claimedWatch3Mission"] as? Boolean)
            ?: (expectedMissionType == RewardClaimType.MISSION_WATCH_3)
        val claimedFav2Mission = (responseMap["claimedFav2Mission"] as? Boolean)
            ?: (expectedMissionType == RewardClaimType.MISSION_FAV_2)
        val claimedLike2Mission = (responseMap["claimedLike2Mission"] as? Boolean)
            ?: (expectedMissionType == RewardClaimType.MISSION_LIKE_2)
        val serverEpochMs = readIntegralLongExact(responseMap["serverEpochMs"]) ?: resolveEstimatedServerNowMs()

        // Re-read `/reward_wallets/{uid}` from Firestore to obtain the complete authoritative wallet document
        // (preserving purchasedCoinsBalance, dailyStreakCount, and all mission flags without writing from client).
        val walletReadResult = fetchRewardWalletFromFirestore()
        if (walletReadResult.isFailure) {
            return Result.failure(
                walletReadResult.exceptionOrNull()
                    ?: IllegalStateException("UNAVAILABLE: تعذر إعادة قراءة محفظة المكافآت بعد نجاح الدالة السحابية claimMissionReward")
            )
        }
        val fetchedWallet = walletReadResult.getOrNull()
        val authoritativeWallet = fetchedWallet ?: RewardWalletState(
            uid = expectedUid,
            freePointsBalance = freePointsBalance,
            lifetimeEarnedFreePoints = lifetimeEarnedFreePoints,
            lifetimeSpentFreePoints = lifetimeSpentFreePoints,
            purchasedCoinsBalance = purchasedCoinsBalance,
            lastDailyClaimDayIndex = lastDailyClaimDayIndex,
            dailyStreakCount = dailyStreakCount,
            claimedWatch3Mission = claimedWatch3Mission,
            claimedFav2Mission = claimedFav2Mission,
            claimedLike2Mission = claimedLike2Mission,
            lastClaimId = claimId,
            lastClaimPointsDelta = if (pointsAwarded > 0) pointsAwarded else expectedMissionType.pointsAwarded,
            updatedAtEpochMs = serverEpochMs,
            existsInCloud = true
        )

        return Result.success(
            MissionRewardCallableOutcome(
                status = status,
                alreadyClaimed = alreadyClaimed,
                uid = expectedUid,
                missionType = expectedMissionType,
                claimId = claimId,
                ledgerEntryId = ledgerEntryId,
                progressId = progressId,
                dayIndex = dayIndex,
                pointsAwarded = pointsAwarded,
                verifiedEvidenceIds = verifiedEvidenceIds,
                freePointsBalance = authoritativeWallet.freePointsBalance,
                lifetimeEarnedFreePoints = authoritativeWallet.lifetimeEarnedFreePoints,
                lifetimeSpentFreePoints = authoritativeWallet.lifetimeSpentFreePoints,
                purchasedCoinsBalance = authoritativeWallet.purchasedCoinsBalance,
                dailyStreakCount = authoritativeWallet.dailyStreakCount,
                lastDailyClaimDayIndex = authoritativeWallet.lastDailyClaimDayIndex,
                claimedWatch3Mission = authoritativeWallet.claimedWatch3Mission,
                claimedFav2Mission = authoritativeWallet.claimedFav2Mission,
                claimedLike2Mission = authoritativeWallet.claimedLike2Mission,
                serverEpochMs = serverEpochMs,
                syncedWallet = authoritativeWallet
            )
        )
    }

    /**
     * Simulates the server-side `claimMissionReward` Cloud Function execution during local JVM/Robolectric
     * tests (mirroring `functions/src/index.ts` `claimMissionRewardHandler` semantics: Fail-Closed
     * `/reward_config/global` and `/reward_missions/{missionType}` checks when seeded, suspension checks,
     * idempotency returning `ALREADY_CLAIMED` before evidence check, server-side subcollection evidence
     * discovery scanning past invalid candidates, atomic 4-doc persistence across `reward_wallets`,
     * `reward_claims`, `reward_ledger` (`CREDIT_MISSION`), and `reward_progress`, and strict preservation
     * of `purchasedCoinsBalance`).
     */
    private fun simulateServerClaimMissionRewardCallableInMemory(
        authenticatedUid: String,
        missionType: RewardClaimType,
        serverNowMs: Long
    ): Result<Map<String, Any?>> = synchronized(inMemoryFirestoreLock) {
        simulatedMissionRewardCallableFailureForTest?.let { simErr ->
            return@synchronized Result.failure(simErr)
        }
        if (isInMemoryUserSuspendedLocked(authenticatedUid)) {
            return@synchronized Result.failure(
                SecurityException("PERMISSION_DENIED: ACCOUNT_SUSPENDED: الحساب موقوف حالياً ولا يمكنه استلام مكافآت المهام.")
            )
        }

        // Check /reward_config/global when explicitly configured in test environment
        val rewardConfigDoc = inMemoryRewardGlobalConfigDoc
        if (rewardConfigDoc != null) {
            val enabledVal = rewardConfigDoc["rewardsSystemEnabled"]
            if (enabledVal !== java.lang.Boolean.TRUE) {
                return@synchronized Result.failure(
                    IllegalStateException("FAILED_PRECONDITION: REWARDS_DISABLED: نظام المكافآت غير مفعّل حالياً.")
                )
            }
        }

        // Check /reward_missions/{missionType} when explicitly configured in test environment
        val missionConfigDoc = inMemoryRewardMissionsDocs[missionType.wireValue]
        if (missionConfigDoc != null && missionConfigDoc["enabled"] == java.lang.Boolean.FALSE) {
            return@synchronized Result.failure(
                IllegalStateException("FAILED_PRECONDITION: MISSION_DISABLED: المهمة (${missionType.wireValue}) معطّلة حالياً في إعدادات المهام.")
            )
        }

        val pointsAwarded = missionType.pointsAwarded
        val requiredEvidenceCount = missionType.requiredEvidenceCount
        val configuredMaxBalance = ((rewardConfigDoc?.get("maxFreePointsBalance") as? Number)?.toLong()
            ?: 1_000_000L).toInt()

        val serverUtcDayIndex = serverNowMs / 86_400_000L
        val deterministicClaimId = missionType.expectedClaimId(authenticatedUid, serverUtcDayIndex)
        val claimSuffix = when (missionType) {
            RewardClaimType.MISSION_WATCH_3 -> "watch_3"
            RewardClaimType.MISSION_FAV_2 -> "fav_2"
            RewardClaimType.MISSION_LIKE_2 -> "like_2"
            RewardClaimType.DAILY_CHECKIN -> "daily"
        }
        val deterministicLedgerId = "ledger_mission_${authenticatedUid}_$claimSuffix"
        val deterministicProgressId = "${authenticatedUid}_${missionType.wireValue}"

        val existingWalletMap = inMemoryRewardWalletsDocs[authenticatedUid]
        val beforeWallet = if (existingWalletMap != null) {
            parseRewardWalletStateFromMap(authenticatedUid, existingWalletMap)
                ?: return@synchronized Result.failure(
                    IllegalStateException("INTERNAL: وثيقة محفظة المكافآت الحالية في Firestore غير صالحة")
                )
        } else {
            null
        }

        val existingClaimMap = inMemoryRewardClaimsDocs[deterministicClaimId]
        val existingLedgerMap = inMemoryRewardLedgerDocs[deterministicLedgerId]
        val existingProgressMap = inMemoryRewardProgressDocs[deterministicProgressId]
        val isWalletFlagClaimed = beforeWallet != null && when (missionType) {
            RewardClaimType.MISSION_WATCH_3 -> beforeWallet.claimedWatch3Mission
            RewardClaimType.MISSION_FAV_2 -> beforeWallet.claimedFav2Mission
            RewardClaimType.MISSION_LIKE_2 -> beforeWallet.claimedLike2Mission
            RewardClaimType.DAILY_CHECKIN -> false
        }
        val isProgressClaimed = (existingProgressMap?.get("claimed") as? Boolean) == true
        val isAlreadyClaimed = existingClaimMap != null ||
            existingLedgerMap != null ||
            isWalletFlagClaimed ||
            isProgressClaimed

        if (isAlreadyClaimed) {
            val currentWallet = beforeWallet ?: RewardWalletState(
                uid = authenticatedUid,
                existsInCloud = false
            )
            val storedEvidenceIds = (existingClaimMap?.get("evidenceIds") as? List<*>)
                ?.mapNotNull { it as? String }
                .orEmpty()
            return@synchronized Result.success(
                mapOf(
                    "status" to DailyCheckInCallableStatus.ALREADY_CLAIMED.wireValue,
                    "alreadyClaimed" to true,
                    "uid" to authenticatedUid,
                    "missionType" to missionType.wireValue,
                    "claimId" to deterministicClaimId,
                    "ledgerEntryId" to deterministicLedgerId,
                    "progressId" to deterministicProgressId,
                    "dayIndex" to serverUtcDayIndex,
                    "pointsAwarded" to 0L,
                    "verifiedEvidenceIds" to storedEvidenceIds,
                    "freePointsBalance" to currentWallet.freePointsBalance.toLong(),
                    "lifetimeEarnedFreePoints" to currentWallet.lifetimeEarnedFreePoints.toLong(),
                    "lifetimeSpentFreePoints" to currentWallet.lifetimeSpentFreePoints.toLong(),
                    "purchasedCoinsBalance" to currentWallet.purchasedCoinsBalance.toLong(),
                    "dailyStreakCount" to currentWallet.dailyStreakCount.toLong(),
                    "lastDailyClaimDayIndex" to currentWallet.lastDailyClaimDayIndex,
                    "claimedWatch3Mission" to (missionType == RewardClaimType.MISSION_WATCH_3 || currentWallet.claimedWatch3Mission),
                    "claimedFav2Mission" to (missionType == RewardClaimType.MISSION_FAV_2 || currentWallet.claimedFav2Mission),
                    "claimedLike2Mission" to (missionType == RewardClaimType.MISSION_LIKE_2 || currentWallet.claimedLike2Mission),
                    "serverEpochMs" to serverNowMs
                )
            )
        }

        // Discover and validate evidence directly from server user subcollection, scanning past invalid candidates
        val verifiedEvidenceIds: List<String> = when (missionType) {
            RewardClaimType.MISSION_WATCH_3 -> {
                inMemoryUserWatchHistoryDocs[authenticatedUid].orEmpty().keys
                    .map { it.trim() }
                    .distinct()
                    .sorted()
                    .filter { epId -> isSingleWatchHistoryDocValidInMemoryLocked(authenticatedUid, epId, serverNowMs) }
                    .take(requiredEvidenceCount)
            }
            RewardClaimType.MISSION_FAV_2 -> {
                inMemoryUserFavoritesDocs[authenticatedUid].orEmpty().keys
                    .map { it.trim() }
                    .distinct()
                    .sorted()
                    .filter { sId -> isSingleFavoriteDocValidInMemoryLocked(authenticatedUid, sId, serverNowMs) }
                    .take(requiredEvidenceCount)
            }
            RewardClaimType.MISSION_LIKE_2 -> {
                inMemoryUserLikesDocs[authenticatedUid].orEmpty().keys
                    .map { it.trim() }
                    .distinct()
                    .sorted()
                    .filter { epId -> isSingleLikeDocValidInMemoryLocked(authenticatedUid, epId, serverNowMs) }
                    .take(requiredEvidenceCount)
            }
            RewardClaimType.DAILY_CHECKIN -> emptyList()
        }

        if (verifiedEvidenceIds.size < requiredEvidenceCount) {
            return@synchronized Result.failure(
                IllegalStateException(
                    "FAILED_PRECONDITION: INSUFFICIENT_EVIDENCE: لم تكتمل شروط المهمة (${missionType.wireValue}) بعد؛ الأدلة الصالحة المؤكدة (${verifiedEvidenceIds.size}/$requiredEvidenceCount)."
                )
            )
        }

        val effectiveNowMs = maxOf(serverNowMs, beforeWallet?.updatedAtEpochMs ?: 0L)
        val balanceBefore = beforeWallet?.freePointsBalance ?: 0
        val balanceAfter = balanceBefore + pointsAwarded
        val lifetimeEarnedAfter = (beforeWallet?.lifetimeEarnedFreePoints ?: 0) + pointsAwarded
        if (balanceAfter > configuredMaxBalance || lifetimeEarnedAfter > configuredMaxBalance) {
            return@synchronized Result.failure(
                IllegalStateException("RESOURCE_EXHAUSTED: MAX_BALANCE_EXCEEDED: تجاوز الحد الأقصى المسموح به لرصيد النقاط المجانية ($configuredMaxBalance).")
            )
        }

        val nextWalletRes = computeNextWalletStateForClaim(
            uid = authenticatedUid,
            claimId = deterministicClaimId,
            claimType = missionType,
            serverUtcDayIndex = serverUtcDayIndex,
            nowEpochMs = effectiveNowMs,
            beforeWallet = beforeWallet
        )
        if (nextWalletRes.isFailure) {
            return@synchronized Result.failure(nextWalletRes.exceptionOrNull()!!)
        }
        val afterWallet = nextWalletRes.getOrThrow()
        val claimRecord = RewardClaimRecord(
            claimId = deterministicClaimId,
            uid = authenticatedUid,
            claimType = missionType,
            pointsAwarded = pointsAwarded,
            dayIndex = serverUtcDayIndex,
            evidenceIds = verifiedEvidenceIds,
            walletBalanceAfter = afterWallet.freePointsBalance,
            claimedAtEpochMs = effectiveNowMs
        )

        val walletPayload = rewardWalletStateToFirestoreMap(afterWallet)
        val claimPayload = rewardClaimRecordToFirestoreMap(claimRecord)
        val ledgerPayload = mapOf(
            "entryId" to deterministicLedgerId,
            "uid" to authenticatedUid,
            "txType" to "CREDIT_MISSION",
            "reason" to missionType.wireValue,
            "claimType" to missionType.wireValue,
            "referenceId" to deterministicClaimId,
            "pointsDelta" to pointsAwarded.toLong(),
            "balanceBefore" to balanceBefore.toLong(),
            "balanceAfter" to afterWallet.freePointsBalance.toLong(),
            "dayIndex" to serverUtcDayIndex,
            "streakAfterClaim" to afterWallet.dailyStreakCount.toLong(),
            "createdAt" to java.time.Instant.ofEpochMilli(effectiveNowMs).toString(),
            "createdAtEpochMs" to effectiveNowMs
        )
        val progressPayload = mapOf(
            "progressId" to deterministicProgressId,
            "uid" to authenticatedUid,
            "missionId" to missionType.wireValue,
            "dayIndex" to serverUtcDayIndex,
            "currentCount" to verifiedEvidenceIds.size.toLong(),
            "targetCount" to requiredEvidenceCount.toLong(),
            "completed" to true,
            "claimed" to true,
            "updatedAtEpochMs" to effectiveNowMs
        )

        val walletValidation = validateRewardWalletDocAgainstRules(authenticatedUid, walletPayload)
        if (walletValidation.isFailure) {
            return@synchronized Result.failure(walletValidation.exceptionOrNull()!!)
        }
        val claimValidation = validateRewardClaimDocAgainstRules(
            expectedClaimId = deterministicClaimId,
            expectedUserId = authenticatedUid,
            expectedDayIndex = serverUtcDayIndex,
            data = claimPayload
        )
        if (claimValidation.isFailure) {
            return@synchronized Result.failure(claimValidation.exceptionOrNull()!!)
        }

        simulatedRewardClaimCommitInterceptorForTest?.invoke()?.let { simCommitErr ->
            return@synchronized Result.failure(simCommitErr)
        }
        simulatedRewardWalletWriteFailureForTest?.let { simWalletErr ->
            return@synchronized Result.failure(simWalletErr)
        }
        simulatedRewardClaimWriteFailureForTest?.let { simClaimErr ->
            return@synchronized Result.failure(simClaimErr)
        }

        // Server-side authoritative transaction persistence in emulator store (not a client direct write)
        inMemoryRewardWalletsDocs[authenticatedUid] = walletPayload
        inMemoryRewardClaimsDocs[deterministicClaimId] = claimPayload
        inMemoryRewardLedgerDocs[deterministicLedgerId] = ledgerPayload
        inMemoryRewardProgressDocs[deterministicProgressId] = progressPayload

        Result.success(
            mapOf(
                "status" to DailyCheckInCallableStatus.CLAIMED.wireValue,
                "alreadyClaimed" to false,
                "uid" to authenticatedUid,
                "missionType" to missionType.wireValue,
                "claimId" to deterministicClaimId,
                "ledgerEntryId" to deterministicLedgerId,
                "progressId" to deterministicProgressId,
                "dayIndex" to serverUtcDayIndex,
                "pointsAwarded" to pointsAwarded.toLong(),
                "verifiedEvidenceIds" to verifiedEvidenceIds,
                "freePointsBalance" to afterWallet.freePointsBalance.toLong(),
                "lifetimeEarnedFreePoints" to afterWallet.lifetimeEarnedFreePoints.toLong(),
                "lifetimeSpentFreePoints" to afterWallet.lifetimeSpentFreePoints.toLong(),
                "purchasedCoinsBalance" to afterWallet.purchasedCoinsBalance.toLong(),
                "dailyStreakCount" to afterWallet.dailyStreakCount.toLong(),
                "lastDailyClaimDayIndex" to afterWallet.lastDailyClaimDayIndex,
                "claimedWatch3Mission" to afterWallet.claimedWatch3Mission,
                "claimedFav2Mission" to afterWallet.claimedFav2Mission,
                "claimedLike2Mission" to afterWallet.claimedLike2Mission,
                "serverEpochMs" to effectiveNowMs
            )
        )
    }

    /**
     * Phase 2H, Phase 2I-2 & Phase 2K Direct-Write Guard:
     * Direct client-side Firestore writes to `reward_wallets` and `reward_claims` are strictly
     * removed and prohibited for all [RewardClaimType] values:
     * - Daily check-in claims (`DAILY_CHECKIN`) MUST go through [invokeClaimDailyCheckInCallable] (`claimDailyCheckIn`).
     * - Mission reward claims (`MISSION_WATCH_3`, `MISSION_FAV_2`, `MISSION_LIKE_2`) MUST go through
     *   [invokeClaimMissionRewardCallable] (`claimMissionReward`).
     */
    @Suppress("UNUSED_PARAMETER")
    suspend fun executeAtomicRewardClaimInFirestore(
        claimType: RewardClaimType,
        explicitEvidenceIds: List<String>? = null
    ): Result<RewardClaimTransitionOutcome> {
        val activeUid = resolveActiveAuthUid()
        if (activeUid.isNullOrBlank() || activeUid == "local_device") {
            return Result.failure(
                SecurityException("PERMISSION_DENIED: يجب تسجيل الدخول بحساب موثق للمطالبة بالمكافآت (وضع الضيف غير مصرح)")
            )
        }
        return when (claimType) {
            RewardClaimType.DAILY_CHECKIN -> Result.failure(
                UnsupportedOperationException(
                    "DIRECT_DAILY_CHECKIN_WRITE_REMOVED: تمت إزالة الكتابة المباشرة للمطالبة اليومية من العميل؛ يجب استخدام الدالة السحابية claimDailyCheckIn."
                )
            )
            RewardClaimType.MISSION_WATCH_3,
            RewardClaimType.MISSION_FAV_2,
            RewardClaimType.MISSION_LIKE_2 -> Result.failure(
                UnsupportedOperationException(
                    "DIRECT_MISSION_REWARD_WRITE_REMOVED: تمت إزالة الكتابة المباشرة لمكافآت المهام (${claimType.wireValue}) من العميل؛ يجب استخدام الدالة السحابية claimMissionReward."
                )
            )
        }
    }

    // =========================================================================
    // PHASE 2L-2A — EPISODE UNLOCK DETERMINISTIC IDs, CALLABLE, RECEIPT VERIFICATION & CONFIG
    // =========================================================================

    fun validateEpisodeUnlockAuthUidOrThrow(rawUid: String?): String =
        Companion.validateEpisodeUnlockAuthUidOrThrow(rawUid)

    fun validateEpisodeUnlockCatalogIdOrThrow(rawId: String?, fieldLabel: String): String =
        Companion.validateEpisodeUnlockCatalogIdOrThrow(rawId, fieldLabel)

    fun computeEpisodeUnlockCanonicalSha256(
        uid: String,
        seriesId: String,
        episodeId: String
    ): String = Companion.computeEpisodeUnlockCanonicalSha256(uid, seriesId, episodeId)

    fun buildEpisodeUnlockRedemptionId(
        uid: String,
        seriesId: String,
        episodeId: String
    ): String = Companion.buildEpisodeUnlockRedemptionId(uid, seriesId, episodeId)

    fun buildEpisodeUnlockLedgerEntryId(
        uid: String,
        seriesId: String,
        episodeId: String
    ): String = Companion.buildEpisodeUnlockLedgerEntryId(uid, seriesId, episodeId)

    fun formatEpisodeUnlockUtcIsoTimestamp(
        epochMs: Long
    ): String = Companion.formatEpisodeUnlockUtcIsoTimestamp(epochMs)

    /**
     * Phase 2L-2A — Parses a raw `/reward_config/global` field map into a [RewardFeatureConfigState]
     * enforcing Fail-Closed semantics:
     * - Missing map, non-boolean `rewardsSystemEnabled`, or `rewardsSystemEnabled != true` -> `rewardsSystemEnabled = false`.
     * - Non-boolean `redemptionEnabled` or `redemptionEnabled != true` -> `redemptionEnabled = false`.
     * - `isEpisodeUnlockAvailable` is true ONLY when both flags are strictly Boolean `true`.
     */
    fun parseRewardFeatureConfigFromMap(
        data: Map<String, Any?>?
    ): RewardFeatureConfigState {
        if (data == null) {
            return RewardFeatureConfigState(
                documentExists = false,
                rewardsSystemEnabled = false,
                redemptionEnabled = false
            )
        }
        val rewardsEnabled = (data["rewardsSystemEnabled"] as? Boolean) == true
        val redemptionEnabled = (data["redemptionEnabled"] as? Boolean) == true
        val dailyBasePoints = (readIntegralLongExact(data["dailyCheckInBasePoints"])?.takeIf { it in 1L..100_000L } ?: 50L).toInt()
        val maxFreeBalance = (readIntegralLongExact(data["maxFreePointsBalance"])?.takeIf { it in 1L..100_000_000L } ?: 1_000_000L).toInt()
        val updatedAtMs = readIntegralLongExact(data["updatedAtEpochMs"])?.takeIf { it >= 0L } ?: 0L
        return RewardFeatureConfigState(
            documentExists = true,
            rewardsSystemEnabled = rewardsEnabled,
            redemptionEnabled = redemptionEnabled,
            dailyCheckInBasePoints = dailyBasePoints,
            maxFreePointsBalance = maxFreeBalance,
            updatedAtEpochMs = updatedAtMs
        )
    }

    /**
     * Phase 2L-2A — Read-only Fail-Closed check of `/reward_config/global`.
     *
     * Returns [RewardFeatureConfigState] where `isEpisodeUnlockAvailable` is `true` ONLY when:
     * 1. Caller is an authenticated non-suspended user (`uid != null && uid != "local_device"`).
     * 2. `/reward_config/global` exists in Firestore and can be read without error.
     * 3. `rewardsSystemEnabled === true` (strict Boolean) AND `redemptionEnabled === true` (strict Boolean).
     *
     * Missing document, read failure, missing fields, or any non-true value always resolves to disabled (`false`).
     */
    suspend fun fetchRewardFeatureConfigFromFirestore(): RewardFeatureConfigState {
        val activeUid = resolveActiveAuthUid()
        if (activeUid.isNullOrBlank() || activeUid == "local_device") {
            return RewardFeatureConfigState()
        }
        if (runCatching { validateEpisodeUnlockAuthUidOrThrow(activeUid) }.isFailure) {
            return RewardFeatureConfigState()
        }

        if (isRobolectricWithoutEmulatorEnv) {
            return synchronized(inMemoryFirestoreLock) {
                if (simulatedRewardConfigReadFailureForTest != null) {
                    return@synchronized RewardFeatureConfigState()
                }
                if (isInMemoryUserSuspendedLocked(activeUid)) {
                    return@synchronized RewardFeatureConfigState()
                }
                val rawDoc = inMemoryRewardGlobalConfigDoc
                    ?: return@synchronized RewardFeatureConfigState()
                parseRewardFeatureConfigFromMap(rawDoc)
            }
        }

        val db = firestoreOrNull ?: return RewardFeatureConfigState()
        val currentUser = authOrNull?.currentUser
        if (currentUser != null) {
            runCatching { currentUser.getIdToken(false).await() }
        }
        val docRef = db.collection("reward_config").document("global")
        return try {
            val snap = try {
                docRef.get().await()
            } catch (readErr: Exception) {
                if (readErr is CancellationException) throw readErr
                if (currentUser != null && isPermissionDeniedFirestoreException(readErr)) {
                    runCatching { currentUser.getIdToken(true).await() }
                    docRef.get().await()
                } else {
                    throw readErr
                }
            }
            if (!snap.exists()) {
                RewardFeatureConfigState()
            } else {
                parseRewardFeatureConfigFromMap(snap.data)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, docRef.path)
            RewardFeatureConfigState()
        }
    }

    /**
     * Convenience Fail-Closed boolean check for `/reward_config/global` episode unlock availability.
     */
    suspend fun isEpisodeUnlockFeatureEnabledFailClosed(): Boolean =
        fetchRewardFeatureConfigFromFirestore().isEpisodeUnlockAvailable

    /**
     * Phase 2L-2A — Validates a `/reward_redemptions/{redemptionId}` document against the exact
     * server-written `RewardRedemptionDocument` schema (`functions/src/index.ts`, lines 1636–1647 & 2205–2216):
     * - Requires all 10 schema keys (`REQUIRED_REWARD_REDEMPTION_KEYS`) and rejects unexpected keys.
     * - Validates `uid == expectedUid` (and valid authenticated UID format).
     * - Validates `redemptionType == "EPISODE_UNLOCK"`.
     * - Validates `seriesId` and `episodeId` match `^[A-Za-z0-9_-]{1,120}$` with no leading/trailing spaces.
     * - Validates `targetId == episodeId`.
     * - Computes deterministic `expectedRedemptionId = buildEpisodeUnlockRedemptionId(uid, seriesId, episodeId)`
     *   and `expectedLedgerEntryId = buildEpisodeUnlockLedgerEntryId(uid, seriesId, episodeId)`.
     * - Validates `docId == expectedRedemptionId`, `data["redemptionId"] == expectedRedemptionId`,
     *   and `data["ledgerEntryId"] == expectedLedgerEntryId`.
     * - Validates `pointsCost` is an integer in `1..10_000`.
     * - Validates `createdAtEpochMs > 0` and `createdAt` is an ISO-8601 UTC string ending with `"Z"`.
     */
    fun validateAndParseEpisodeUnlockReceipt(
        docId: String,
        expectedUid: String,
        data: Map<String, Any?>?
    ): Result<VerifiedEpisodeUnlockReceipt> {
        val validUid = try {
            validateEpisodeUnlockAuthUidOrThrow(expectedUid)
        } catch (e: Exception) {
            return Result.failure(e)
        }
        if (data == null) {
            return Result.failure(
                IllegalArgumentException("INVALID_RECEIPT_SCHEMA: وثيقة إيصال فتح الحلقة فارغة أو مفقودة.")
            )
        }
        val missingKeys = REQUIRED_REWARD_REDEMPTION_KEYS.filter { it !in data || data[it] == null }
        if (missingKeys.isNotEmpty()) {
            return Result.failure(
                IllegalArgumentException("INVALID_RECEIPT_SCHEMA: إيصال فتح الحلقة يفتقد حقولاً إلزامية: $missingKeys")
            )
        }
        val extraKeys = data.keys - REQUIRED_REWARD_REDEMPTION_KEYS
        if (extraKeys.isNotEmpty()) {
            return Result.failure(
                IllegalArgumentException("INVALID_RECEIPT_SCHEMA: إيصال فتح الحلقة يحتوي على حقول غير معتمدة: $extraKeys")
            )
        }

        val docUid = data["uid"] as? String
        if (docUid != validUid) {
            return Result.failure(
                SecurityException("INVALID_RECEIPT_UID: معرّف المستخدم في إيصال فتح الحلقة لا يطابق المستخدم المصادق.")
            )
        }

        val redemptionType = data["redemptionType"] as? String
        if (redemptionType != EPISODE_UNLOCK_REDEMPTION_TYPE) {
            return Result.failure(
                IllegalArgumentException("INVALID_RECEIPT_TYPE: نوع الاسترداد ($redemptionType) ليس $EPISODE_UNLOCK_REDEMPTION_TYPE.")
            )
        }

        val rawSeriesId = data["seriesId"] as? String
        val rawEpisodeId = data["episodeId"] as? String
        val validSeriesId = try {
            validateEpisodeUnlockCatalogIdOrThrow(rawSeriesId, "seriesId")
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val validEpisodeId = try {
            validateEpisodeUnlockCatalogIdOrThrow(rawEpisodeId, "episodeId")
        } catch (e: Exception) {
            return Result.failure(e)
        }

        val targetId = data["targetId"] as? String
        if (targetId != validEpisodeId) {
            return Result.failure(
                IllegalArgumentException("INVALID_RECEIPT_TARGET_ID: الحقل targetId ($targetId) لا يطابق episodeId ($validEpisodeId).")
            )
        }

        val expectedRedemptionId = buildEpisodeUnlockRedemptionId(validUid, validSeriesId, validEpisodeId)
        val expectedLedgerEntryId = buildEpisodeUnlockLedgerEntryId(validUid, validSeriesId, validEpisodeId)

        val fieldRedemptionId = data["redemptionId"] as? String
        if (docId != expectedRedemptionId || fieldRedemptionId != expectedRedemptionId) {
            return Result.failure(
                IllegalArgumentException(
                    "INVALID_RECEIPT_REDEMPTION_ID: معرّف الإيصال (docId=$docId, redemptionId=$fieldRedemptionId) لا يطابق المعرّف الحتمي المتوقع ($expectedRedemptionId)."
                )
            )
        }

        val fieldLedgerEntryId = data["ledgerEntryId"] as? String
        if (fieldLedgerEntryId != expectedLedgerEntryId) {
            return Result.failure(
                IllegalArgumentException(
                    "INVALID_RECEIPT_LEDGER_ID: معرّف قيد الدفتر ($fieldLedgerEntryId) لا يطابق المعرّف الحتمي المتوقع ($expectedLedgerEntryId)."
                )
            )
        }

        val pointsCostLong = readIntegralLongExact(data["pointsCost"])
        if (pointsCostLong == null || pointsCostLong !in 1L..MAX_EPISODE_UNLOCK_POINTS_COST) {
            return Result.failure(
                IllegalArgumentException(
                    "INVALID_RECEIPT_POINTS_COST: تكلفة النقاط في الإيصال (${data["pointsCost"]}) غير صالحة؛ يجب أن تكون عدداً صحيحاً بين 1 و$MAX_EPISODE_UNLOCK_POINTS_COST."
                )
            )
        }

        val createdAtEpochMs = readIntegralLongExact(data["createdAtEpochMs"])
        if (createdAtEpochMs == null || createdAtEpochMs <= 0L) {
            return Result.failure(
                IllegalArgumentException("INVALID_RECEIPT_TIMESTAMP: الحقل createdAtEpochMs غير صالح.")
            )
        }

        val createdAt = data["createdAt"] as? String
        val expectedIsoCreatedAt = formatEpisodeUnlockUtcIsoTimestamp(createdAtEpochMs)
        if (createdAt.isNullOrBlank() || createdAt != expectedIsoCreatedAt) {
            return Result.failure(
                IllegalArgumentException(
                    "INVALID_RECEIPT_CREATED_AT: الحقل createdAt ($createdAt) غير صالح أو لا يطابق createdAtEpochMs ($expectedIsoCreatedAt)."
                )
            )
        }

        return Result.success(
            VerifiedEpisodeUnlockReceipt(
                redemptionId = expectedRedemptionId,
                uid = validUid,
                redemptionType = EPISODE_UNLOCK_REDEMPTION_TYPE,
                targetId = validEpisodeId,
                seriesId = validSeriesId,
                episodeId = validEpisodeId,
                pointsCost = pointsCostLong.toInt(),
                ledgerEntryId = expectedLedgerEntryId,
                createdAtEpochMs = createdAtEpochMs,
                createdAt = createdAt
            )
        )
    }

    /**
     * Validates a `/reward_redemptions/{redemptionId}` document against a specific target
     * `(expectedUid, expectedSeriesId, expectedEpisodeId)` and optional `expectedPointsCost`.
     */
    fun validateAndParseEpisodeUnlockReceiptForTarget(
        docId: String,
        expectedUid: String,
        expectedSeriesId: String,
        expectedEpisodeId: String,
        data: Map<String, Any?>?,
        expectedPointsCost: Int? = null
    ): Result<VerifiedEpisodeUnlockReceipt> {
        val validTargetSeriesId = try {
            validateEpisodeUnlockCatalogIdOrThrow(expectedSeriesId, "seriesId")
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val validTargetEpisodeId = try {
            validateEpisodeUnlockCatalogIdOrThrow(expectedEpisodeId, "episodeId")
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val parsed = validateAndParseEpisodeUnlockReceipt(docId, expectedUid, data)
            .getOrElse { return Result.failure(it) }
        if (parsed.seriesId != validTargetSeriesId) {
            return Result.failure(
                IllegalArgumentException("INVALID_RECEIPT_SERIES_MISMATCH: المسلسل في الإيصال (${parsed.seriesId}) لا يطابق المطلوب ($validTargetSeriesId).")
            )
        }
        if (parsed.episodeId != validTargetEpisodeId || parsed.targetId != validTargetEpisodeId) {
            return Result.failure(
                IllegalArgumentException("INVALID_RECEIPT_EPISODE_MISMATCH: الحلقة في الإيصال (${parsed.episodeId}) لا تطابق المطلوبة ($validTargetEpisodeId).")
            )
        }
        if (expectedPointsCost != null && parsed.pointsCost != expectedPointsCost) {
            return Result.failure(
                IllegalArgumentException("INVALID_RECEIPT_COST_MISMATCH: تكلفة النقاط في الإيصال (${parsed.pointsCost}) لا تطابق تكلفة الحلقة ($expectedPointsCost).")
            )
        }
        return Result.success(parsed)
    }

    /**
     * Phase 2L-2A — Fetches the authenticated user's own `/reward_redemptions` documents from
     * Cloud Firestore using a `uid`-constrained `list` query (`whereEqualTo("uid", activeUid)`),
     * strictly consistent with `firestore.rules` (`allow list: if (isSignedIn() && resource.data.uid == request.auth.uid) || isAdmin()`).
     *
     * Security Invariants:
     * - Never calls `.document(redemptionId).get()` on a potentially nonexistent receipt document
     *   (which would fail under Firestore Rules' `resource != null` Existence-Oracle guard).
     * - Never reads or trusts local `SharedPreferences` or any locally stored Boolean as unlock proof.
     * - Validates every returned receipt document against the complete deterministic ID and schema contract;
     *   any malformed or forged document is rejected and excluded.
     *
     * @return Map keyed by `"$seriesId:$episodeId"` ([VerifiedEpisodeUnlockReceipt.compositeEpisodeKey])
     *         to the verified [VerifiedEpisodeUnlockReceipt].
     */
    suspend fun fetchVerifiedEpisodeUnlockReceiptsFromFirestore(): Result<Map<String, VerifiedEpisodeUnlockReceipt>> {
        val activeUid = resolveActiveAuthUid()
        val validUid = try {
            validateEpisodeUnlockAuthUidOrThrow(activeUid)
        } catch (e: Exception) {
            return Result.failure(e)
        }

        if (isRobolectricWithoutEmulatorEnv) {
            return synchronized(inMemoryFirestoreLock) {
                simulatedRewardRedemptionsReadFailureForTest?.let { simErr ->
                    return@synchronized Result.failure(simErr)
                }
                if (isInMemoryUserSuspendedLocked(validUid)) {
                    return@synchronized Result.failure(
                        SecurityException("PERMISSION_DENIED: ACCOUNT_SUSPENDED: الحساب موقوف ولا يمكنه قراءة إيصالات فتح الحلقات.")
                    )
                }
                val userDocs = inMemoryRewardRedemptionsDocs.entries
                    .filter { (_, doc) -> doc["uid"] == validUid }
                val verifiedByEpisodeKey = LinkedHashMap<String, VerifiedEpisodeUnlockReceipt>()
                for ((docId, docData) in userDocs) {
                    val parsedRes = validateAndParseEpisodeUnlockReceipt(
                        docId = docId,
                        expectedUid = validUid,
                        data = docData
                    )
                    if (parsedRes.isSuccess) {
                        val receipt = parsedRes.getOrThrow()
                        verifiedByEpisodeKey[receipt.compositeEpisodeKey] = receipt
                    }
                }
                Result.success(verifiedByEpisodeKey)
            }
        }

        val db = firestoreOrNull
            ?: return Result.failure(IllegalStateException("UNAVAILABLE: خدمة Cloud Firestore غير متاحة"))
        val currentUser = authOrNull?.currentUser
        if (currentUser != null) {
            runCatching { currentUser.getIdToken(false).await() }
        }
        return try {
            val query = db.collection("reward_redemptions").whereEqualTo("uid", validUid)
            val snap = try {
                query.get().await()
            } catch (readErr: Exception) {
                if (readErr is CancellationException) throw readErr
                if (currentUser != null && isPermissionDeniedFirestoreException(readErr)) {
                    runCatching { currentUser.getIdToken(true).await() }
                    query.get().await()
                } else {
                    throw readErr
                }
            }
            val verifiedByEpisodeKey = LinkedHashMap<String, VerifiedEpisodeUnlockReceipt>()
            for (doc in snap.documents) {
                val parsedRes = validateAndParseEpisodeUnlockReceipt(
                    docId = doc.id,
                    expectedUid = validUid,
                    data = doc.data
                )
                if (parsedRes.isSuccess) {
                    val receipt = parsedRes.getOrThrow()
                    verifiedByEpisodeKey[receipt.compositeEpisodeKey] = receipt
                }
            }
            Result.success(verifiedByEpisodeKey)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "reward_redemptions")
            Result.failure(e)
        }
    }

    /**
     * Phase 2L-2B-1 — Fetches and validates the single deterministic episode unlock receipt for `(seriesId, episodeId)`
     * and the currently authenticated user using a rules-compatible targeted list query on `/reward_redemptions`:
     * - `whereEqualTo("uid", validUid)`
     * - `whereEqualTo(FieldPath.documentId(), expectedRedemptionId)`
     * - `limit(1)`
     * followed by full 10-field receipt verification via [validateAndParseEpisodeUnlockReceiptForTarget].
     *
     * Avoids direct `.document(expectedRedemptionId).get()` because `firestore.rules` requires `resource != null`
     * on `get`, whereas the targeted `list` query returns an empty snapshot when no receipt exists.
     *
     * - Returns `Result.success(receipt)` ONLY if the exact deterministic receipt document exists and passes all schema checks.
     * - Returns `Result.success(null)` if no receipt document with `expectedRedemptionId` and `uid == validUid` exists.
     * - Returns `Result.failure(...)` if the receipt document exists at `expectedRedemptionId` for `validUid` but is malformed/tampered.
     */
    suspend fun fetchVerifiedEpisodeUnlockReceiptForTargetFromFirestore(
        seriesId: String,
        episodeId: String,
        expectedPointsCost: Int? = null
    ): Result<VerifiedEpisodeUnlockReceipt?> {
        val activeUid = resolveActiveAuthUid()
        val validUid = try {
            validateEpisodeUnlockAuthUidOrThrow(activeUid)
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val validSeriesId = try {
            validateEpisodeUnlockCatalogIdOrThrow(seriesId, "seriesId")
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val validEpisodeId = try {
            validateEpisodeUnlockCatalogIdOrThrow(episodeId, "episodeId")
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val expectedRedemptionId = buildEpisodeUnlockRedemptionId(validUid, validSeriesId, validEpisodeId)

        if (isRobolectricWithoutEmulatorEnv) {
            return synchronized(inMemoryFirestoreLock) {
                simulatedRewardRedemptionsReadFailureForTest?.let { simErr ->
                    return@synchronized Result.failure(simErr)
                }
                if (isInMemoryUserSuspendedLocked(validUid)) {
                    return@synchronized Result.failure(
                        SecurityException("PERMISSION_DENIED: ACCOUNT_SUSPENDED: الحساب موقوف ولا يمكنه التحقق من إيصالات فتح الحلقات.")
                    )
                }
                val matchingDoc = inMemoryRewardRedemptionsDocs[expectedRedemptionId]
                    ?.takeIf { doc -> doc["uid"] == validUid }
                    ?: return@synchronized Result.success(null)

                validateAndParseEpisodeUnlockReceiptForTarget(
                    docId = expectedRedemptionId,
                    expectedUid = validUid,
                    expectedSeriesId = validSeriesId,
                    expectedEpisodeId = validEpisodeId,
                    data = matchingDoc,
                    expectedPointsCost = expectedPointsCost
                )
            }
        }

        val db = firestoreOrNull
            ?: return Result.failure(IllegalStateException("UNAVAILABLE: خدمة Cloud Firestore غير متاحة"))
        val currentUser = authOrNull?.currentUser
        if (currentUser != null) {
            runCatching { currentUser.getIdToken(false).await() }
        }
        return try {
            val query = db.collection("reward_redemptions")
                .whereEqualTo("uid", validUid)
                .whereEqualTo(FieldPath.documentId(), expectedRedemptionId)
                .limit(1)
            val snap = try {
                query.get().await()
            } catch (readErr: Exception) {
                if (readErr is CancellationException) throw readErr
                if (currentUser != null && isPermissionDeniedFirestoreException(readErr)) {
                    runCatching { currentUser.getIdToken(true).await() }
                    query.get().await()
                } else {
                    throw readErr
                }
            }
            val matchingDoc = snap.documents.firstOrNull { doc ->
                doc.id == expectedRedemptionId
            } ?: return Result.success(null)

            validateAndParseEpisodeUnlockReceiptForTarget(
                docId = matchingDoc.id,
                expectedUid = validUid,
                expectedSeriesId = validSeriesId,
                expectedEpisodeId = validEpisodeId,
                data = matchingDoc.data,
                expectedPointsCost = expectedPointsCost
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "reward_redemptions")
            Result.failure(e)
        }
    }

    /**
     * Phase 2L-2A / Phase 2L-2B-0Fix — Verifies whether a specific `(seriesId, episodeId)` is unlocked
     * for the currently authenticated user using [fetchVerifiedEpisodeUnlockReceiptForTargetFromFirestore].
     */
    suspend fun verifyEpisodeUnlockedFromServerReceipts(
        seriesId: String,
        episodeId: String,
        expectedPointsCost: Int? = null
    ): Result<Boolean> = fetchVerifiedEpisodeUnlockReceiptForTargetFromFirestore(
        seriesId = seriesId,
        episodeId = episodeId,
        expectedPointsCost = expectedPointsCost
    ).map { it != null }

    /**
     * Phase 2L-2A — Invokes the authoritative Firebase Cloud Functions v2 Callable `unlockEpisode`
     * in region `us-central1` (`FirebaseFunctions.getInstance("us-central1").getHttpsCallable("unlockEpisode")`).
     *
     * Security & Contract Invariants:
     * 1. Requires a valid authenticated UID (`request.auth.uid` on server; rejects null, blank, `local_device`,
     *    `length > 128`, containing `/`, or leading/trailing whitespace).
     * 2. Validates `seriesId` and `episodeId` against `^[A-Za-z0-9_-]{1,120}$` with no leading/trailing whitespace.
     * 3. Sends ONLY `mapOf("seriesId" to validSeriesId, "episodeId" to validEpisodeId)` in the callable request payload.
     * 4. Strictly parses and validates all 15 response fields of `UnlockEpisodeResponse`, including:
     *    - Exact `status` (`UNLOCKED` or `ALREADY_UNLOCKED` only; rejects any unknown status).
     *    - Exact `redemptionId` (`unlock_<sha256>`) and `ledgerEntryId` (`ledger_unlock_<sha256>`),
     *      even when the server returns `ALREADY_UNLOCKED` for an explicitly free episode.
     *    - Strict accounting invariant `freePointsBalance == lifetimeEarnedFreePoints - lifetimeSpentFreePoints`.
     */
    suspend fun invokeUnlockEpisodeCallable(
        seriesId: String,
        episodeId: String
    ): Result<EpisodeUnlockCallableOutcome> {
        val activeUid = resolveActiveAuthUid()
        val validUid = try {
            validateEpisodeUnlockAuthUidOrThrow(activeUid)
        } catch (unauthErr: SecurityException) {
            recordSanitizedRewardStageDiagnostic(
                stage = "CALLABLE_AUTH",
                attempt = 1,
                claimTypeWireValue = EPISODE_UNLOCK_REDEMPTION_TYPE,
                errorCode = "UNAUTHENTICATED",
                rawErrorMessage = unauthErr.message.orEmpty(),
                activeUid = activeUid
            )
            return Result.failure(unauthErr)
        }

        val validSeriesId = try {
            validateEpisodeUnlockCatalogIdOrThrow(seriesId, "seriesId")
        } catch (argErr: IllegalArgumentException) {
            recordSanitizedRewardStageDiagnostic(
                stage = "CALLABLE_ARG",
                attempt = 1,
                claimTypeWireValue = EPISODE_UNLOCK_REDEMPTION_TYPE,
                errorCode = "INVALID_ARGUMENT",
                rawErrorMessage = argErr.message.orEmpty(),
                activeUid = validUid
            )
            return Result.failure(argErr)
        }

        val validEpisodeId = try {
            validateEpisodeUnlockCatalogIdOrThrow(episodeId, "episodeId")
        } catch (argErr: IllegalArgumentException) {
            recordSanitizedRewardStageDiagnostic(
                stage = "CALLABLE_ARG",
                attempt = 1,
                claimTypeWireValue = EPISODE_UNLOCK_REDEMPTION_TYPE,
                errorCode = "INVALID_ARGUMENT",
                rawErrorMessage = argErr.message.orEmpty(),
                activeUid = validUid
            )
            return Result.failure(argErr)
        }

        val currentUser = authOrNull?.currentUser

        // Send ONLY seriesId and episodeId — never uid, cost, wallet balance, or redemption status
        val requestPayload: Map<String, Any?> = mapOf(
            "seriesId" to validSeriesId,
            "episodeId" to validEpisodeId
        )
        lastEpisodeUnlockCallablePayloadForTest = requestPayload
        episodeUnlockCallablePayloadsHistory.add(requestPayload)
        episodeUnlockCallableInvocationsCounter.incrementAndGet()

        val rawResponseMapResult: Result<Map<String, Any?>> = if (isRobolectricWithoutEmulatorEnv) {
            val delayMs = simulatedRewardClaimOperationDelayMsForTest
            if (delayMs > 0L) {
                kotlinx.coroutines.delay(delayMs)
            }
            val customProvider = customUnlockEpisodeCallableProviderForTest
            if (customProvider != null) {
                val firstTry = runCatching { customProvider(requestPayload) }
                val firstErr = firstTry.exceptionOrNull()
                val refreshHook = customCallableTokenForceRefreshHookForTest
                if (firstTry.isFailure &&
                    firstErr is SecurityException &&
                    firstErr.message.orEmpty().contains("UNAUTHENTICATED", ignoreCase = true) &&
                    refreshHook != null
                ) {
                    val refreshed = runCatching { refreshHook(validUid) }.getOrDefault(false)
                    if (refreshed) {
                        callableIdTokenForceRefreshCounter.incrementAndGet()
                        runCatching { customProvider(requestPayload) }
                    } else {
                        firstTry
                    }
                } else {
                    firstTry
                }
            } else {
                val serverNowMs = resolveEstimatedServerNowMs().coerceAtLeast(1L)
                simulateServerUnlockEpisodeCallableInMemory(
                    authenticatedUid = validUid,
                    seriesId = validSeriesId,
                    episodeId = validEpisodeId,
                    serverNowMs = serverNowMs
                )
            }
        } else {
            executeFirebaseHttpsCallableWithAuthRetry(
                callableName = UNLOCK_EPISODE_CALLABLE_NAME,
                claimTypeWireValue = EPISODE_UNLOCK_REDEMPTION_TYPE,
                activeUid = validUid,
                currentUser = currentUser,
                requestPayload = requestPayload,
                mapInvalidArgument = true
            )
        }

        if (rawResponseMapResult.isFailure) {
            val err = rawResponseMapResult.exceptionOrNull()
                ?: IllegalStateException("INTERNAL: تعذر إتمام استدعاء unlockEpisode")
            recordSanitizedRewardStageDiagnostic(
                stage = "CALLABLE_INVOKE",
                attempt = 1,
                claimTypeWireValue = EPISODE_UNLOCK_REDEMPTION_TYPE,
                errorCode = resolveRewardDiagnosticErrorCode(err),
                rawErrorMessage = err.message.orEmpty(),
                activeUid = validUid
            )
            return Result.failure(err)
        }

        val responseMap = rawResponseMapResult.getOrThrow()
        val parsedOutcomeRes = parseAndSyncEpisodeUnlockCallableOutcome(
            expectedUid = validUid,
            expectedSeriesId = validSeriesId,
            expectedEpisodeId = validEpisodeId,
            responseMap = responseMap
        )
        if (parsedOutcomeRes.isFailure) {
            val parseErr = parsedOutcomeRes.exceptionOrNull()!!
            recordSanitizedRewardStageDiagnostic(
                stage = "CALLABLE_RESPONSE_PARSE",
                attempt = 1,
                claimTypeWireValue = EPISODE_UNLOCK_REDEMPTION_TYPE,
                errorCode = resolveRewardDiagnosticErrorCode(parseErr),
                rawErrorMessage = parseErr.message.orEmpty(),
                activeUid = validUid
            )
        }
        return parsedOutcomeRes
    }

    private suspend fun parseAndSyncEpisodeUnlockCallableOutcome(
        expectedUid: String,
        expectedSeriesId: String,
        expectedEpisodeId: String,
        responseMap: Map<String, Any?>
    ): Result<EpisodeUnlockCallableOutcome> {
        val missingKeys = REQUIRED_UNLOCK_EPISODE_RESPONSE_KEYS.filter { it !in responseMap || responseMap[it] == null }
        if (missingKeys.isNotEmpty()) {
            return Result.failure(
                IllegalStateException("INTERNAL: استجابة الدالة السحابية unlockEpisode تفتقد حقولاً إلزامية: $missingKeys")
            )
        }
        val extraKeys = responseMap.keys - REQUIRED_UNLOCK_EPISODE_RESPONSE_KEYS
        if (extraKeys.isNotEmpty()) {
            return Result.failure(
                IllegalStateException("INTERNAL: استجابة الدالة السحابية unlockEpisode تحتوي على حقول غير معتمدة: $extraKeys")
            )
        }

        val statusWire = responseMap["status"] as? String
        val status = EpisodeUnlockCallableStatus.fromWireValue(statusWire)
            ?: return Result.failure(
                IllegalStateException("INTERNAL: حالة استجابة الدالة السحابية unlockEpisode غير معروفة ($statusWire)")
            )

        val alreadyUnlocked = responseMap["alreadyUnlocked"] as? Boolean
            ?: return Result.failure(
                IllegalStateException("INTERNAL: الحقل alreadyUnlocked في استجابة unlockEpisode يجب أن يكون Boolean")
            )
        val expectedAlreadyUnlocked = (status == EpisodeUnlockCallableStatus.ALREADY_UNLOCKED)
        if (alreadyUnlocked != expectedAlreadyUnlocked) {
            return Result.failure(
                IllegalStateException("INTERNAL: تعارض بين status (${status.wireValue}) و alreadyUnlocked ($alreadyUnlocked) في استجابة unlockEpisode")
            )
        }

        val returnedUid = responseMap["uid"] as? String
        if (returnedUid != expectedUid) {
            return Result.failure(
                SecurityException("PERMISSION_DENIED: معرّف المستخدم في استجابة unlockEpisode ($returnedUid) لا يطابق المستخدم المصادق ($expectedUid)")
            )
        }

        val returnedSeriesId = responseMap["seriesId"] as? String
        if (returnedSeriesId != expectedSeriesId) {
            return Result.failure(
                IllegalStateException("INTERNAL: معرّف المسلسل في استجابة unlockEpisode ($returnedSeriesId) لا يطابق المطلوب ($expectedSeriesId)")
            )
        }

        val returnedEpisodeId = responseMap["episodeId"] as? String
        if (returnedEpisodeId != expectedEpisodeId) {
            return Result.failure(
                IllegalStateException("INTERNAL: معرّف الحلقة في استجابة unlockEpisode ($returnedEpisodeId) لا يطابق المطلوب ($expectedEpisodeId)")
            )
        }

        val expectedRedemptionId = buildEpisodeUnlockRedemptionId(expectedUid, expectedSeriesId, expectedEpisodeId)
        val expectedLedgerEntryId = buildEpisodeUnlockLedgerEntryId(expectedUid, expectedSeriesId, expectedEpisodeId)

        val returnedRedemptionId = responseMap["redemptionId"] as? String
        if (returnedRedemptionId != expectedRedemptionId) {
            return Result.failure(
                IllegalStateException(
                    "INTERNAL: معرّف الإيصال في استجابة unlockEpisode ($returnedRedemptionId) لا يطابق المعرّف الحتمي المتوقع ($expectedRedemptionId)"
                )
            )
        }

        val returnedLedgerEntryId = responseMap["ledgerEntryId"] as? String
        if (returnedLedgerEntryId != expectedLedgerEntryId) {
            return Result.failure(
                IllegalStateException(
                    "INTERNAL: معرّف قيد الدفتر في استجابة unlockEpisode ($returnedLedgerEntryId) لا يطابق المعرّف الحتمي المتوقع ($expectedLedgerEntryId)"
                )
            )
        }

        val pointsDeductedLong = readIntegralLongExact(responseMap["pointsDeducted"])
            ?: return Result.failure(
                IllegalStateException("INTERNAL: الحقل pointsDeducted في استجابة unlockEpisode غير صالح")
            )
        if (status == EpisodeUnlockCallableStatus.UNLOCKED) {
            if (pointsDeductedLong !in 1L..MAX_EPISODE_UNLOCK_POINTS_COST) {
                return Result.failure(
                    IllegalStateException("INTERNAL: قيمة pointsDeducted ($pointsDeductedLong) عند حالة UNLOCKED يجب أن تكون بين 1 و$MAX_EPISODE_UNLOCK_POINTS_COST")
                )
            }
        } else {
            if (pointsDeductedLong != 0L) {
                return Result.failure(
                    IllegalStateException("INTERNAL: قيمة pointsDeducted ($pointsDeductedLong) عند حالة ALREADY_UNLOCKED يجب أن تكون 0")
                )
            }
        }

        val freePointsBalanceLong = readIntegralLongExact(responseMap["freePointsBalance"])
            ?: return Result.failure(
                IllegalStateException("INTERNAL: الحقل freePointsBalance في استجابة unlockEpisode غير صالح")
            )
        val lifetimeEarnedLong = readIntegralLongExact(responseMap["lifetimeEarnedFreePoints"])
            ?: return Result.failure(
                IllegalStateException("INTERNAL: الحقل lifetimeEarnedFreePoints في استجابة unlockEpisode غير صالح")
            )
        val lifetimeSpentLong = readIntegralLongExact(responseMap["lifetimeSpentFreePoints"])
            ?: return Result.failure(
                IllegalStateException("INTERNAL: الحقل lifetimeSpentFreePoints في استجابة unlockEpisode غير صالح")
            )
        val purchasedCoinsLong = readIntegralLongExact(responseMap["purchasedCoinsBalance"])
            ?: return Result.failure(
                IllegalStateException("INTERNAL: الحقل purchasedCoinsBalance في استجابة unlockEpisode غير صالح")
            )

        if (freePointsBalanceLong !in 0L..1_000_000L ||
            lifetimeEarnedLong !in 0L..1_000_000L ||
            lifetimeSpentLong !in 0L..1_000_000L ||
            purchasedCoinsLong !in 0L..1_000_000L
        ) {
            return Result.failure(
                IllegalStateException("INTERNAL: قيم أرصدة المحفظة في استجابة unlockEpisode خارج النطاق المسموح")
            )
        }
        if (freePointsBalanceLong != lifetimeEarnedLong - lifetimeSpentLong) {
            return Result.failure(
                IllegalStateException("INTERNAL: تعارض حسابي في أرصدة استجابة unlockEpisode (freePointsBalance != lifetimeEarnedFreePoints - lifetimeSpentFreePoints)")
            )
        }
        if (status == EpisodeUnlockCallableStatus.UNLOCKED && lifetimeSpentLong < pointsDeductedLong) {
            return Result.failure(
                IllegalStateException("INTERNAL: قيمة lifetimeSpentFreePoints ($lifetimeSpentLong) أقل من pointsDeducted ($pointsDeductedLong)")
            )
        }

        val lastClaimId = responseMap["lastClaimId"] as? String
            ?: return Result.failure(
                IllegalStateException("INTERNAL: الحقل lastClaimId في استجابة unlockEpisode يجب أن يكون String")
            )
        val lastClaimPointsDeltaLong = readIntegralLongExact(responseMap["lastClaimPointsDelta"])
            ?: return Result.failure(
                IllegalStateException("INTERNAL: الحقل lastClaimPointsDelta في استجابة unlockEpisode غير صالح")
            )
        if (lastClaimPointsDeltaLong !in -100_000L..100_000L) {
            return Result.failure(
                IllegalStateException("INTERNAL: الحقل lastClaimPointsDelta ($lastClaimPointsDeltaLong) في استجابة unlockEpisode خارج النطاق المسموح (-100000..100000)")
            )
        }
        if (status == EpisodeUnlockCallableStatus.UNLOCKED) {
            if (lastClaimId.length !in 5..160) {
                return Result.failure(
                    IllegalStateException("INTERNAL: الحقل lastClaimId غير صالح في استجابة UNLOCKED")
                )
            }
        } else {
            if (lastClaimId.isNotEmpty() && lastClaimId.length !in 5..160) {
                return Result.failure(
                    IllegalStateException("INTERNAL: الحقل lastClaimId غير صالح في استجابة ALREADY_UNLOCKED")
                )
            }
        }

        val serverEpochMs = readIntegralLongExact(responseMap["serverEpochMs"])
            ?: return Result.failure(
                IllegalStateException("INTERNAL: الحقل serverEpochMs في استجابة unlockEpisode غير صالح")
            )
        if (serverEpochMs <= 0L) {
            return Result.failure(
                IllegalStateException("INTERNAL: الحقل serverEpochMs يجب أن يكون أكبر من 0")
            )
        }

        val walletReadResult = fetchRewardWalletFromFirestore()
        if (walletReadResult.isFailure) {
            return Result.failure(
                walletReadResult.exceptionOrNull()
                    ?: IllegalStateException("UNAVAILABLE: تعذر إعادة قراءة محفظة المكافآت بعد نجاح الدالة السحابية unlockEpisode")
            )
        }
        val fetchedWallet = walletReadResult.getOrNull()

        return Result.success(
            EpisodeUnlockCallableOutcome(
                status = status,
                alreadyUnlocked = alreadyUnlocked,
                uid = expectedUid,
                seriesId = expectedSeriesId,
                episodeId = expectedEpisodeId,
                redemptionId = expectedRedemptionId,
                ledgerEntryId = expectedLedgerEntryId,
                pointsDeducted = pointsDeductedLong.toInt(),
                freePointsBalance = fetchedWallet?.freePointsBalance ?: freePointsBalanceLong.toInt(),
                lifetimeEarnedFreePoints = fetchedWallet?.lifetimeEarnedFreePoints ?: lifetimeEarnedLong.toInt(),
                lifetimeSpentFreePoints = fetchedWallet?.lifetimeSpentFreePoints ?: lifetimeSpentLong.toInt(),
                purchasedCoinsBalance = fetchedWallet?.purchasedCoinsBalance ?: purchasedCoinsLong.toInt(),
                lastClaimId = fetchedWallet?.lastClaimId ?: lastClaimId,
                lastClaimPointsDelta = fetchedWallet?.lastClaimPointsDelta ?: lastClaimPointsDeltaLong.toInt(),
                serverEpochMs = serverEpochMs,
                syncedWallet = fetchedWallet
            )
        )
    }

    /**
     * Simulates the server-side `unlockEpisode` Cloud Function (`functions/src/index.ts` `unlockEpisodeHandler`)
     * during local JVM/Robolectric tests with 100% contract fidelity:
     * - Enforces Fail-Closed `/reward_config/global` checks (`rewardsSystemEnabled === true` AND `redemptionEnabled === true`).
     * - Enforces suspension check (`PERMISSION_DENIED: ACCOUNT_SUSPENDED`).
     * - Enforces series & episode existence, publication, active rights, and series/episode match.
     * - Enforces strict `isLockedByDefault` and `unlockCostCoins` (`1..10_000`) validation (`INVALID_UNLOCK_COST`).
     * - Enforces bidirectional idempotency between `/reward_redemptions/{redemptionId}` and `/reward_ledger/{ledgerEntryId}`
     *   (`DATA_INTEGRITY_ERROR` on mismatch or partial record).
     * - Debits ONLY `freePointsBalance`, strictly preserving `purchasedCoinsBalance`, `lastClaimId`,
     *   `lastClaimPointsDelta`, `lifetimeEarnedFreePoints`, and daily/mission flags.
     */
    private fun simulateServerUnlockEpisodeCallableInMemory(
        authenticatedUid: String,
        seriesId: String,
        episodeId: String,
        serverNowMs: Long
    ): Result<Map<String, Any?>> = synchronized(inMemoryFirestoreLock) {
        simulatedUnlockEpisodeCallableFailureForTest?.let { simErr ->
            return@synchronized Result.failure(simErr)
        }
        if (isInMemoryUserSuspendedLocked(authenticatedUid)) {
            return@synchronized Result.failure(
                SecurityException("PERMISSION_DENIED: ACCOUNT_SUSPENDED: الحساب موقوف حالياً ولا يمكنه فتح الحلقات بنقاط المكافآت.")
            )
        }

        // Fail-Closed check on /reward_config/global: must exist and have both flags explicitly true
        val rewardConfigDoc = inMemoryRewardGlobalConfigDoc
            ?: return@synchronized Result.failure(
                IllegalStateException(
                    "FAILED_PRECONDITION: REWARDS_DISABLED: وثيقة إعدادات المكافآت (/reward_config/global) غير موجودة — النظام مغلق افتراضياً (Fail-Closed)."
                )
            )
        if (rewardConfigDoc["rewardsSystemEnabled"] !== java.lang.Boolean.TRUE) {
            return@synchronized Result.failure(
                IllegalStateException(
                    "FAILED_PRECONDITION: REWARDS_DISABLED: نظام المكافآت غير مفعّل حالياً (يجب أن يكون rewardsSystemEnabled === true صراحةً)."
                )
            )
        }
        if (rewardConfigDoc["redemptionEnabled"] !== java.lang.Boolean.TRUE) {
            return@synchronized Result.failure(
                IllegalStateException(
                    "FAILED_PRECONDITION: REDEMPTION_DISABLED: ميزة فتح الحلقات واستبدال نقاط المكافآت غير مفعّلة حالياً (يجب أن يكون redemptionEnabled === true صراحةً)."
                )
            )
        }

        val seriesDoc = inMemorySeriesDocs[seriesId]
            ?: return@synchronized Result.failure(
                IllegalStateException("FAILED_PRECONDITION: SERIES_NOT_FOUND: المسلسل المطلوب ($seriesId) غير موجود.")
            )
        val rightsExpireMs = readIntegralLongExact(seriesDoc["rightsExpireAtEpochMs"]) ?: 0L
        if (rightsExpireMs <= serverNowMs) {
            return@synchronized Result.failure(
                IllegalStateException("FAILED_PRECONDITION: SERIES_RIGHTS_EXPIRED: انتهت صلاحية حقوق عرض المسلسل ($seriesId).")
            )
        }
        if (!isSeriesDocPublishedInMemoryLocked(seriesId, serverNowMs)) {
            return@synchronized Result.failure(
                IllegalStateException("FAILED_PRECONDITION: SERIES_NOT_PUBLISHED: المسلسل ($seriesId) غير منشور أو غير متاح في الدليل العام.")
            )
        }

        val episodeDoc = inMemoryEpisodeDocs[seriesId]?.get(episodeId)
            ?: return@synchronized Result.failure(
                IllegalStateException("FAILED_PRECONDITION: EPISODE_NOT_FOUND: الحلقة المطلوبة ($episodeId) غير موجودة ضمن المسلسل ($seriesId).")
            )
        if (episodeDoc["seriesId"] != seriesId) {
            return@synchronized Result.failure(
                IllegalStateException("FAILED_PRECONDITION: EPISODE_SERIES_MISMATCH: الحلقة ($episodeId) لا تنتمي إلى المسلسل ($seriesId).")
            )
        }
        if ((episodeDoc["isPublished"] as? Boolean) != true || (episodeDoc["seriesIsPublished"] as? Boolean) != true) {
            return@synchronized Result.failure(
                IllegalStateException("FAILED_PRECONDITION: EPISODE_NOT_PUBLISHED: الحلقة ($episodeId) غير منشورة حالياً للجمهور.")
            )
        }

        val existingWalletMap = inMemoryRewardWalletsDocs[authenticatedUid]
        val beforeWallet = if (existingWalletMap != null) {
            parseRewardWalletStateFromMap(authenticatedUid, existingWalletMap)
                ?: return@synchronized Result.failure(
                    IllegalStateException("FAILED_PRECONDITION: INVALID_WALLET_SCHEMA: وثيقة محفظة المكافآت الحالية في Firestore غير متوافقة مع المخطط المعتمد.")
                )
        } else {
            null
        }

        val redemptionId = buildEpisodeUnlockRedemptionId(authenticatedUid, seriesId, episodeId)
        val ledgerEntryId = buildEpisodeUnlockLedgerEntryId(authenticatedUid, seriesId, episodeId)

        val isLockedByDefault = episodeDoc["isLockedByDefault"]
        if (isLockedByDefault !is Boolean) {
            return@synchronized Result.failure(
                IllegalStateException("FAILED_PRECONDITION: INVALID_UNLOCK_COST: حقل قفل الحلقة (isLockedByDefault) مفقود أو غير منطقي.")
            )
        }

        if (!isLockedByDefault) {
            return@synchronized Result.success(
                mapOf(
                    "status" to EpisodeUnlockCallableStatus.ALREADY_UNLOCKED.wireValue,
                    "alreadyUnlocked" to true,
                    "uid" to authenticatedUid,
                    "seriesId" to seriesId,
                    "episodeId" to episodeId,
                    "redemptionId" to redemptionId,
                    "ledgerEntryId" to ledgerEntryId,
                    "pointsDeducted" to 0L,
                    "freePointsBalance" to (beforeWallet?.freePointsBalance ?: 0).toLong(),
                    "lifetimeEarnedFreePoints" to (beforeWallet?.lifetimeEarnedFreePoints ?: 0).toLong(),
                    "lifetimeSpentFreePoints" to (beforeWallet?.lifetimeSpentFreePoints ?: 0).toLong(),
                    "purchasedCoinsBalance" to (beforeWallet?.purchasedCoinsBalance ?: 0).toLong(),
                    "lastClaimId" to (beforeWallet?.lastClaimId ?: ""),
                    "lastClaimPointsDelta" to (beforeWallet?.lastClaimPointsDelta ?: 0).toLong(),
                    "serverEpochMs" to serverNowMs
                )
            )
        }

        val rawUnlockCost = readIntegralLongExact(episodeDoc["unlockCostCoins"])
        if (rawUnlockCost == null || rawUnlockCost !in 1L..MAX_EPISODE_UNLOCK_POINTS_COST) {
            return@synchronized Result.failure(
                IllegalStateException(
                    "FAILED_PRECONDITION: INVALID_UNLOCK_COST: تكلفة فتح الحلقة المقفلة بنقاط المكافآت غير صالحة (${episodeDoc["unlockCostCoins"]})؛ يجب أن تكون عدداً صحيحاً بين 1 و$MAX_EPISODE_UNLOCK_POINTS_COST."
                )
            )
        }
        val unlockPointsCost = rawUnlockCost.toInt()

        // Bidirectional idempotency verification between /reward_redemptions and /reward_ledger
        val existingRedemption = inMemoryRewardRedemptionsDocs[redemptionId]
        val existingLedger = inMemoryRewardLedgerDocs[ledgerEntryId]
        if (existingRedemption != null || existingLedger != null) {
            if (existingRedemption == null || existingLedger == null) {
                return@synchronized Result.failure(
                    IllegalStateException(
                        "FAILED_PRECONDITION: DATA_INTEGRITY_ERROR: تعارض في سجلات فتح الحلقة؛ وجود وثيقة واحدة فقط دون الأخرى."
                    )
                )
            }
            val receiptValid = validateAndParseEpisodeUnlockReceiptForTarget(
                docId = redemptionId,
                expectedUid = authenticatedUid,
                expectedSeriesId = seriesId,
                expectedEpisodeId = episodeId,
                data = existingRedemption,
                expectedPointsCost = unlockPointsCost
            ).isSuccess
            val ledgerValid = existingLedger["entryId"] == ledgerEntryId &&
                existingLedger["uid"] == authenticatedUid &&
                existingLedger["txType"] == "DEBIT_REDEMPTION" &&
                existingLedger["referenceId"] == redemptionId &&
                readIntegralLongExact(existingLedger["pointsDelta"]) == -rawUnlockCost
            if (!receiptValid || !ledgerValid) {
                return@synchronized Result.failure(
                    IllegalStateException(
                        "FAILED_PRECONDITION: DATA_INTEGRITY_ERROR: عدم تطابق بيانات إيصال فتح الحلقة أو قيد دفتر النقاط مع المستخدم أو الحلقة أو التكلفة."
                    )
                )
            }
            return@synchronized Result.success(
                mapOf(
                    "status" to EpisodeUnlockCallableStatus.ALREADY_UNLOCKED.wireValue,
                    "alreadyUnlocked" to true,
                    "uid" to authenticatedUid,
                    "seriesId" to seriesId,
                    "episodeId" to episodeId,
                    "redemptionId" to redemptionId,
                    "ledgerEntryId" to ledgerEntryId,
                    "pointsDeducted" to 0L,
                    "freePointsBalance" to (beforeWallet?.freePointsBalance ?: 0).toLong(),
                    "lifetimeEarnedFreePoints" to (beforeWallet?.lifetimeEarnedFreePoints ?: 0).toLong(),
                    "lifetimeSpentFreePoints" to (beforeWallet?.lifetimeSpentFreePoints ?: 0).toLong(),
                    "purchasedCoinsBalance" to (beforeWallet?.purchasedCoinsBalance ?: 0).toLong(),
                    "lastClaimId" to (beforeWallet?.lastClaimId ?: ""),
                    "lastClaimPointsDelta" to (beforeWallet?.lastClaimPointsDelta ?: 0).toLong(),
                    "serverEpochMs" to serverNowMs
                )
            )
        }

        if (beforeWallet == null || beforeWallet.freePointsBalance < unlockPointsCost) {
            val available = beforeWallet?.freePointsBalance ?: 0
            return@synchronized Result.failure(
                IllegalStateException(
                    "FAILED_PRECONDITION: INSUFFICIENT_FREE_POINTS: رصيد نقاط المكافآت المجانية الحالي ($available) غير كافٍ لفتح الحلقة (المطلوب: $unlockPointsCost نقطة)."
                )
            )
        }

        val balanceBefore = beforeWallet.freePointsBalance
        val balanceAfter = balanceBefore - unlockPointsCost
        val lifetimeSpentAfter = beforeWallet.lifetimeSpentFreePoints + unlockPointsCost
        val effectiveNowMs = maxOf(serverNowMs, beforeWallet.updatedAtEpochMs)
        val serverUtcDayIndex = effectiveNowMs / 86_400_000L

        val afterWallet = beforeWallet.copy(
            freePointsBalance = balanceAfter,
            lifetimeSpentFreePoints = lifetimeSpentAfter,
            // Preserves lifetimeEarnedFreePoints, purchasedCoinsBalance, lastClaimId, lastClaimPointsDelta, and all daily/mission flags
            updatedAtEpochMs = effectiveNowMs,
            existsInCloud = true
        )

        val walletPayload = rewardWalletStateToFirestoreMap(afterWallet)
        val walletValidation = validateRewardWalletDocAgainstRules(authenticatedUid, walletPayload)
        if (walletValidation.isFailure) {
            return@synchronized Result.failure(walletValidation.exceptionOrNull()!!)
        }

        val createdAtIso = formatEpisodeUnlockUtcIsoTimestamp(effectiveNowMs)
        val ledgerPayload = mapOf(
            "entryId" to ledgerEntryId,
            "uid" to authenticatedUid,
            "txType" to "DEBIT_REDEMPTION",
            "reason" to "EPISODE_UNLOCK:$seriesId:$episodeId",
            "claimType" to EPISODE_UNLOCK_REDEMPTION_TYPE,
            "referenceId" to redemptionId,
            "pointsDelta" to -rawUnlockCost,
            "balanceBefore" to balanceBefore.toLong(),
            "balanceAfter" to balanceAfter.toLong(),
            "dayIndex" to serverUtcDayIndex,
            "streakAfterClaim" to afterWallet.dailyStreakCount.toLong(),
            "createdAt" to createdAtIso,
            "createdAtEpochMs" to effectiveNowMs
        )
        val redemptionPayload = mapOf(
            "redemptionId" to redemptionId,
            "uid" to authenticatedUid,
            "redemptionType" to EPISODE_UNLOCK_REDEMPTION_TYPE,
            "targetId" to episodeId,
            "seriesId" to seriesId,
            "episodeId" to episodeId,
            "pointsCost" to rawUnlockCost,
            "ledgerEntryId" to ledgerEntryId,
            "createdAtEpochMs" to effectiveNowMs,
            "createdAt" to createdAtIso
        )

        inMemoryRewardWalletsDocs[authenticatedUid] = walletPayload
        inMemoryRewardLedgerDocs[ledgerEntryId] = ledgerPayload
        inMemoryRewardRedemptionsDocs[redemptionId] = redemptionPayload

        Result.success(
            mapOf(
                "status" to EpisodeUnlockCallableStatus.UNLOCKED.wireValue,
                "alreadyUnlocked" to false,
                "uid" to authenticatedUid,
                "seriesId" to seriesId,
                "episodeId" to episodeId,
                "redemptionId" to redemptionId,
                "ledgerEntryId" to ledgerEntryId,
                "pointsDeducted" to rawUnlockCost,
                "freePointsBalance" to afterWallet.freePointsBalance.toLong(),
                "lifetimeEarnedFreePoints" to afterWallet.lifetimeEarnedFreePoints.toLong(),
                "lifetimeSpentFreePoints" to afterWallet.lifetimeSpentFreePoints.toLong(),
                "purchasedCoinsBalance" to afterWallet.purchasedCoinsBalance.toLong(),
                "lastClaimId" to afterWallet.lastClaimId,
                "lastClaimPointsDelta" to afterWallet.lastClaimPointsDelta.toLong(),
                "serverEpochMs" to effectiveNowMs
            )
        )
    }

    companion object {
        private const val TAG = "FirebaseCloudManager"
        private const val LOWERCASE_HEX_DIGITS = "0123456789abcdef"
        const val CALLABLE_FUNCTIONS_REGION = "us-central1"
        const val CLAIM_DAILY_CHECK_IN_CALLABLE_NAME = "claimDailyCheckIn"
        const val CLAIM_MISSION_REWARD_CALLABLE_NAME = "claimMissionReward"
        const val UNLOCK_EPISODE_CALLABLE_NAME = "unlockEpisode"
        const val EPISODE_UNLOCK_REDEMPTION_TYPE = "EPISODE_UNLOCK"
        const val MAX_EPISODE_UNLOCK_POINTS_COST = 10_000L
        private val EPISODE_UNLOCK_SLUG_ID_REGEX = Regex("""^[A-Za-z0-9_-]{1,120}$""")

        val REQUIRED_REWARD_REDEMPTION_KEYS = setOf(
            "redemptionId",
            "uid",
            "redemptionType",
            "targetId",
            "seriesId",
            "episodeId",
            "pointsCost",
            "ledgerEntryId",
            "createdAtEpochMs",
            "createdAt"
        )

        val REQUIRED_UNLOCK_EPISODE_RESPONSE_KEYS = setOf(
            "status",
            "alreadyUnlocked",
            "uid",
            "seriesId",
            "episodeId",
            "redemptionId",
            "ledgerEntryId",
            "pointsDeducted",
            "freePointsBalance",
            "lifetimeEarnedFreePoints",
            "lifetimeSpentFreePoints",
            "purchasedCoinsBalance",
            "lastClaimId",
            "lastClaimPointsDelta",
            "serverEpochMs"
        )

        /**
         * Validates an authenticated caller UID using the exact backend rules (`functions/src/index.ts`, lines 1693–1702),
         * plus rejecting leading or trailing whitespace.
         */
        fun validateEpisodeUnlockAuthUidOrThrow(rawUid: String?): String {
            if (rawUid == null) {
                throw SecurityException(
                    "UNAUTHENTICATED: يجب تسجيل الدخول بحساب موثق لفتح الحلقة بنقاط المكافآت المجانية."
                )
            }
            val cleanUid = rawUid.trim()
            if (cleanUid.isEmpty() ||
                cleanUid != rawUid ||
                cleanUid.equals("local_device", ignoreCase = true) ||
                cleanUid.length > 128 ||
                cleanUid.contains('/')
            ) {
                throw SecurityException(
                    "UNAUTHENTICATED: يجب تسجيل الدخول بحساب موثق لفتح الحلقة بنقاط المكافآت المجانية."
                )
            }
            return cleanUid
        }

        /**
         * Validates a `seriesId` or `episodeId` using the exact backend rules (`functions/src/index.ts`, lines 1704–1720):
         * must match `^[A-Za-z0-9_-]{1,120}$` with no leading or trailing whitespace (`cleanId == rawId`).
         */
        fun validateEpisodeUnlockCatalogIdOrThrow(
            rawId: String?,
            fieldLabel: String
        ): String {
            if (rawId == null) {
                throw IllegalArgumentException(
                    "INVALID_ARGUMENT: معرّف ($fieldLabel) غير صالح أو مفقود."
                )
            }
            val cleanId = rawId.trim()
            if (cleanId.isEmpty() ||
                cleanId != rawId ||
                !EPISODE_UNLOCK_SLUG_ID_REGEX.matches(cleanId)
            ) {
                throw IllegalArgumentException(
                    "INVALID_ARGUMENT: معرّف ($fieldLabel) غير صالح أو مفقود."
                )
            }
            return cleanId
        }

        /**
         * Computes the exact deterministic 64-character lowercase SHA-256 hex digest over the length-prefixed
         * UTF-8 canonical string (`functions/src/index.ts`, lines 1731–1748):
         *   `episode_unlock|u:${uid.length}:${uid}|s:${seriesId.length}:${seriesId}|e:${episodeId.length}:${episodeId}`
         */
        fun computeEpisodeUnlockCanonicalSha256(
            uid: String,
            seriesId: String,
            episodeId: String
        ): String {
            val validUid = validateEpisodeUnlockAuthUidOrThrow(uid)
            val validSeriesId = validateEpisodeUnlockCatalogIdOrThrow(seriesId, "seriesId")
            val validEpisodeId = validateEpisodeUnlockCatalogIdOrThrow(episodeId, "episodeId")
            val canonicalKey =
                "episode_unlock|u:${validUid.length}:$validUid|s:${validSeriesId.length}:$validSeriesId|e:${validEpisodeId.length}:$validEpisodeId"
            val digestBytes = MessageDigest.getInstance("SHA-256")
                .digest(canonicalKey.toByteArray(Charsets.UTF_8))
            val sb = StringBuilder(digestBytes.size * 2)
            for (b in digestBytes) {
                val v = b.toInt() and 0xFF
                sb.append(LOWERCASE_HEX_DIGITS[v ushr 4])
                sb.append(LOWERCASE_HEX_DIGITS[v and 0x0F])
            }
            return sb.toString()
        }

        /**
         * Builds the deterministic `/reward_redemptions/{redemptionId}` document ID (`unlock_<sha256>`, 71 chars).
         */
        fun buildEpisodeUnlockRedemptionId(
            uid: String,
            seriesId: String,
            episodeId: String
        ): String = "unlock_${computeEpisodeUnlockCanonicalSha256(uid, seriesId, episodeId)}"

        /**
         * Builds the deterministic `/reward_ledger/{entryId}` document ID (`ledger_unlock_<sha256>`, 78 chars).
         */
        fun buildEpisodeUnlockLedgerEntryId(
            uid: String,
            seriesId: String,
            episodeId: String
        ): String = "ledger_unlock_${computeEpisodeUnlockCanonicalSha256(uid, seriesId, episodeId)}"

        private val UTC_ISO_MILLIS_FORMATTER: java.time.format.DateTimeFormatter =
            java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US)
                .withZone(java.time.ZoneOffset.UTC)

        /**
         * Formats [epochMs] to the exact UTC ISO-8601 millisecond string (`YYYY-MM-DDTHH:mm:ss.sssZ`)
         * matching JavaScript's `new Date(epochMs).toISOString()` in Cloud Functions.
         */
        fun formatEpisodeUnlockUtcIsoTimestamp(epochMs: Long): String =
            UTC_ISO_MILLIS_FORMATTER.format(java.time.Instant.ofEpochMilli(epochMs))

        val MIGRATED_MISSION_CALLABLE_CLAIM_TYPES = setOf(
            RewardClaimType.MISSION_WATCH_3,
            RewardClaimType.MISSION_FAV_2,
            RewardClaimType.MISSION_LIKE_2
        )
        const val EXPECTED_PACKAGE_NAME = "com.aistudio.dramaplus.rtxwkm"
        const val FOUNDING_PRIMARY_OWNER_EMAIL = "elkwmndo8778@gmail.com"
        const val DEFAULT_CLOUDINARY_CLOUD_NAME = "drama-plus66"
        const val DEFAULT_CLOUDINARY_UNSIGNED_POSTER_PRESET = "drama_plus_posters_unsigned"
        const val MAX_POSTER_IMAGE_BYTES = 8 * 1024 * 1024
        const val CLOUD_WATCH_SYNC_INTERVAL_MS = 20_000L
        const val MIN_PERIODIC_POSITION_DELTA_MS = 2_500
        const val MIN_FORCED_POSITION_DELTA_MS = 1_000
        const val GOOGLE_TIME_CALIBRATION_URL = "https://www.googleapis.com/generate_204"
        const val MAX_CALIBRATION_RTT_MS = 60_000L
        const val CALIBRATION_TTL_MS = 15 * 60 * 1_000L
        const val SERVER_QUERY_SAFETY_BUFFER_MS = 60_000L
        private const val LEGACY_DEMO_SERIES_ID = "series_crimson_shadow"
        private const val LEGACY_DEMO_SERIES_TIMESTAMP_MS = 1794685463901L
        private const val LEGACY_DEMO_FIRESTORE_EPISODE_ID = "series_crimson_shadow_ep_5_3846"
        const val MAX_COMMENT_DELETE_BATCH_SIZE = 450
        private val ERROR_CODE_REGEX = Regex("""\[\d+\]|\b(10|16|7|12500|12501|12502):""")
        private val SLUG_ID_REGEX = Regex("""^[A-Za-z0-9_-]{3,120}$""")

        val ALLOWED_REWARD_CLAIM_DELTAS = setOf(20L, 30L, 50L, 90L)

        val REQUIRED_REWARD_WALLET_KEYS = setOf(
            "uid",
            "freePointsBalance",
            "lifetimeEarnedFreePoints",
            "lifetimeSpentFreePoints",
            "purchasedCoinsBalance",
            "lastDailyClaimDayIndex",
            "dailyStreakCount",
            "claimedWatch3Mission",
            "claimedFav2Mission",
            "claimedLike2Mission",
            "lastClaimId",
            "lastClaimPointsDelta",
            "updatedAtEpochMs"
        )

        val REQUIRED_REWARD_CLAIM_KEYS = setOf(
            "claimId",
            "uid",
            "claimType",
            "pointsAwarded",
            "dayIndex",
            "evidenceIds",
            "walletBalanceAfter",
            "claimedAtEpochMs"
        )

        val REQUIRED_WATCH_HISTORY_KEYS = setOf(
            "userId",
            "seriesId",
            "episodeId",
            "episodeNumber",
            "positionMs",
            "durationMs",
            "updatedAtEpochMs"
        )

        val REQUIRED_USER_FAVORITE_KEYS = setOf(
            "userId",
            "seriesId",
            "addedAtEpochMs"
        )

        val ALLOWED_SERIES_CATEGORIES = setOf("drama", "action", "romance", "comedy", "thriller")
        val ALLOWED_PUBLICATION_STATUSES = setOf("draft", "publishing", "published", "unpublishing")
        val ALLOWED_LICENSE_TYPES = setOf(
            "original",
            "exclusive_license",
            "non_exclusive_license",
            "creative_commons",
            "public_domain"
        )
        const val PERPETUAL_RIGHTS_EXPIRY_EPOCH_MS = 9_999_999_999_999L

        val REQUIRED_SERIES_KEYS = setOf(
            "seriesId",
            "title",
            "description",
            "category",
            "isFeatured",
            "isExclusive",
            "isPublished",
            "publicationStatus",
            "publicCatalogEligible",
            "rightsExpireAtEpochMs",
            "publishedEpisodesCount",
            "totalEpisodesCount",
            "publishedToAudienceEpisodesCount",
            "lastPublishedBatchIndex",
            "totalPublishBatches",
            "updatedAtEpochMs",
            "updatedByUid"
        )

        val ALLOWED_SERIES_KEYS = REQUIRED_SERIES_KEYS + setOf(
            "tagline",
            "secondaryCategory",
            "coverKey",
            "coverImageUrl",
            "rating",
            "releaseYear",
            "cast",
            "director",
            "ageRating",
            "viewsCount",
            "viewsCountLabel",
            "rightsHolder",
            "licenseType",
            "lastMutatedEpisodeId"
        )

        val REQUIRED_EPISODE_KEYS = setOf(
            "episodeId",
            "seriesId",
            "episodeNumber",
            "title",
            "synopsis",
            "durationLabel",
            "durationSeconds",
            "videoUrl",
            "isPublished",
            "seriesIsPublished",
            "isLockedByDefault",
            "unlockCostCoins",
            "updatedAtEpochMs"
        )

        val ALLOWED_EPISODE_KEYS = REQUIRED_EPISODE_KEYS + "updatedByUid"

        val REQUIRED_PUBLIC_STATUS_KEYS = setOf(
            "maintenanceMode",
            "forceUpdateRequired",
            "minSupportedVersion",
            "announcementBanner",
            "updatedAtEpochMs"
        )

        val ALLOWED_PUBLIC_STATUS_KEYS = REQUIRED_PUBLIC_STATUS_KEYS + setOf(
            "catalogUpdatedAtEpochMs",
            "updatedByUid"
        )

        val REQUIRED_ADMIN_SETTINGS_KEYS = setOf(
            "monthlyPriceUsd",
            "annualPriceUsd",
            "freeTrialDays",
            "premiumAdFreeEnabled",
            "premiumUltraHdEnabled",
            "adsEnabled",
            "bannerAdsEnabled",
            "preRollVideoAdsEnabled",
            "interstitialFrequencyEpisodes",
            "updatedAtEpochMs"
        )

        val ALLOWED_ADMIN_SETTINGS_KEYS = REQUIRED_ADMIN_SETTINGS_KEYS + setOf(
            "premiumEarlyAccessEnabled",
            "premiumOfflineDownloadEnabled",
            "vipBadgeLabel",
            "adNetworkProviderLabel",
            "updatedByUid"
        )

        val REQUIRED_SERIES_RIGHTS_KEYS = setOf(
            "seriesId",
            "rightsHolder",
            "licenseType",
            "contractReferenceNumber",
            "contractSummaryAndTerms",
            "authorizedRegions",
            "licenseValidFromEpochMs",
            "verifiedByUid",
            "updatedAtEpochMs"
        )

        val ALLOWED_SERIES_RIGHTS_KEYS = REQUIRED_SERIES_RIGHTS_KEYS + setOf(
            "contractDocumentSha256",
            "licensorContactEmail",
            "licenseExpiresAtEpochMs",
            "internalNotes"
        )

        private val SHA256_HEX_REGEX = Regex("""^[a-fA-F0-9]{64}$""")

        private val HTTPS_URL_REGEX = Regex("""^https://[^\s]+$""")

        private val CLOUDINARY_TRUSTED_VIDEO_URL_REGEX = Regex(
            """^https://([a-zA-Z0-9-]+\.)?res\.cloudinary\.com/[a-zA-Z0-9_-]+/video/upload/[^?#\s]+\.(mp4|MP4|m3u8|M3U8|mpd|MPD|webm|WEBM)(\?[a-zA-Z0-9_=&%-]*)?$"""
        )

        private val FIREBASE_STORAGE_TRUSTED_VIDEO_URL_REGEX = Regex(
            """^https://(firebasestorage\.googleapis\.com/v0/b/|storage\.googleapis\.com/)[^?#\s]+\.(mp4|MP4|m3u8|M3U8|mpd|MPD|webm|WEBM)(\?[a-zA-Z0-9_=&%.-]*)?$"""
        )
    }
}

