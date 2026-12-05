package com.example.data

import android.content.Context
import com.example.core.AppConfig
import com.example.security.DeviceSecurityHelper
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.UUID

class AuthRepository(private val context: Context) {

    private val auth: FirebaseAuth = AppConfig.firebaseAuth(context)
    private val db = AppConfig.firestore(context)

    val currentUser: FirebaseUser?
        get() = auth.currentUser

    fun observeAuthState(): Flow<FirebaseUser?> = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            trySend(firebaseAuth.currentUser)
        }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }

    suspend fun signUp(email: String, password: String): Result<FirebaseUser> {
        val integrity = DeviceSecurityHelper.checkAppIntegrity(context)
        if (!integrity.isClean) {
            return Result.failure(IllegalStateException(integrity.reason ?: "App integrity check failed."))
        }

        val cleanEmail = email.trim()
        if (cleanEmail.isEmpty() || !cleanEmail.contains("@")) {
            return Result.failure(IllegalArgumentException("Please enter a valid email address."))
        }
        if (password.length < 6) {
            return Result.failure(IllegalArgumentException("Password must be at least 6 characters."))
        }

        return try {
            val hardwareId = DeviceSecurityHelper.getHardwareDeviceId(context)
            val result = auth.createUserWithEmailAndPassword(cleanEmail, password).await()
            val user = result.user ?: return Result.failure(IllegalStateException("Account creation failed."))
            val sessionToken = UUID.randomUUID().toString()
            val userDocPath = "${AppConfig.COL_USERS}/${user.uid}"

            val initialDoc = mapOf(
                "uid" to user.uid,
                "email" to (user.email ?: cleanEmail),
                "boundDeviceId" to hardwareId,
                "activeDeviceId" to hardwareId,
                "activeSessionToken" to sessionToken,
                "planType" to "none",
                "hasUsedTrial" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )

            try {
                db.collection(AppConfig.COL_USERS)
                    .document(user.uid)
                    .set(initialDoc)
                    .await()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                handleFirestoreError(e, OperationType.CREATE, userDocPath)
                withContext(NonCancellable) { auth.signOut() }
                return Result.failure(IllegalStateException(e.friendlyMessage("Failed to initialize user profile.")))
            }

            Result.success(user)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.friendlyMessage("Sign up failed.")))
        }
    }

    suspend fun login(email: String, password: String): Result<FirebaseUser> {
        val integrity = DeviceSecurityHelper.checkAppIntegrity(context)
        if (!integrity.isClean) {
            return Result.failure(IllegalStateException(integrity.reason ?: "App integrity check failed."))
        }

        val cleanEmail = email.trim()
        if (cleanEmail.isEmpty() || password.isEmpty()) {
            return Result.failure(IllegalArgumentException("Email and password are required."))
        }

        return try {
            val hardwareId = DeviceSecurityHelper.getHardwareDeviceId(context)
            val result = auth.signInWithEmailAndPassword(cleanEmail, password).await()
            val user = result.user ?: return Result.failure(IllegalStateException("Login failed."))
            val userDocRef = db.collection(AppConfig.COL_USERS).document(user.uid)
            val userDocPath = "${AppConfig.COL_USERS}/${user.uid}"

            val snapshot = try {
                userDocRef.get(Source.SERVER).await()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                handleFirestoreError(e, OperationType.GET, userDocPath)
                withContext(NonCancellable) { auth.signOut() }
                return Result.failure(IllegalStateException("Unable to verify device lock with server. Check your connection."))
            }

            val sessionToken = UUID.randomUUID().toString()

            if (!snapshot.exists()) {
                val createdDoc = mapOf(
                    "uid" to user.uid,
                    "email" to (user.email ?: cleanEmail),
                    "boundDeviceId" to hardwareId,
                    "activeDeviceId" to hardwareId,
                    "activeSessionToken" to sessionToken,
                    "planType" to "none",
                    "hasUsedTrial" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                try {
                    userDocRef.set(createdDoc).await()
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    handleFirestoreError(e, OperationType.CREATE, userDocPath)
                    withContext(NonCancellable) { auth.signOut() }
                    return Result.failure(IllegalStateException(e.friendlyMessage("Failed to register device lock.")))
                }
                return Result.success(user)
            }

            val boundDeviceId = snapshot.getString("boundDeviceId").orEmpty()
            if (boundDeviceId.isNotEmpty() && boundDeviceId != hardwareId) {
                withContext(NonCancellable) { auth.signOut() }
                return Result.failure(
                    IllegalStateException("Account locked to another device. Only the original registered phone may sign in.")
                )
            }

            val updatePayload = if (boundDeviceId.isEmpty()) {
                mapOf(
                    "boundDeviceId" to hardwareId,
                    "activeDeviceId" to hardwareId,
                    "activeSessionToken" to sessionToken,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            } else {
                mapOf(
                    "activeDeviceId" to hardwareId,
                    "activeSessionToken" to sessionToken,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            }

            try {
                userDocRef.update(updatePayload).await()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                handleFirestoreError(e, OperationType.UPDATE, userDocPath)
                withContext(NonCancellable) { auth.signOut() }
                return Result.failure(IllegalStateException(e.friendlyMessage("Session lock failed.")))
            }

            Result.success(user)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.friendlyMessage("Invalid email or password.")))
        }
    }

    suspend fun verifyExistingSessionDeviceLock(): Result<Unit> {
        val integrity = DeviceSecurityHelper.checkAppIntegrity(context)
        if (!integrity.isClean) {
            signOut()
            return Result.failure(IllegalStateException(integrity.reason ?: "Integrity check failed."))
        }
        val user = auth.currentUser ?: return Result.failure(IllegalStateException("Not signed in."))
        val hardwareId = DeviceSecurityHelper.getHardwareDeviceId(context)
        val userDocPath = "${AppConfig.COL_USERS}/${user.uid}"
        return try {
            val snap = db.collection(AppConfig.COL_USERS).document(user.uid).get(Source.SERVER).await()
            if (snap.exists()) {
                val boundDeviceId = snap.getString("boundDeviceId").orEmpty()
                if (boundDeviceId.isNotEmpty() && boundDeviceId != hardwareId) {
                    signOut()
                    return Result.failure(IllegalStateException("Account locked to another device."))
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, userDocPath)
            // Keep signed in if offline temporarily; real-time listener will enforce once online
            Result.success(Unit)
        }
    }

    suspend fun sendPasswordReset(email: String): Result<Unit> {
        val cleanEmail = email.trim()
        if (cleanEmail.isEmpty() || !cleanEmail.contains("@")) {
            return Result.failure(IllegalArgumentException("Enter your account email first."))
        }
        return try {
            auth.sendPasswordResetEmail(cleanEmail).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.friendlyMessage("Could not send password reset email.")))
        }
    }

    suspend fun signOut() {
        withContext(NonCancellable) {
            runCatching { auth.signOut() }
        }
    }
}
