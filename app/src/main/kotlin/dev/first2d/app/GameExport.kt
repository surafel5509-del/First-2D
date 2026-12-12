package dev.first2d.app

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.OpenableColumns
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import dev.first2d.export.BuildStep
import dev.first2d.export.GameBuilder
import dev.first2d.export.SigningIdentity
import dev.first2d.projects.Project
import java.io.File
import java.io.InputStream
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.cert.X509Certificate
import javax.security.auth.x500.X500Principal

/** Local testing identity, persistent for this editor installation. Never put a private key in an APK. */
private fun signingIdentity(): SigningIdentity {
    val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    val alias = "first2d-game-builds-v1"
    if (!store.containsAlias(alias)) {
        val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
            .setKeySize(2048).setCertificateSubject(X500Principal("CN=First2D Local Games"))
            .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA512)
            .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1, KeyProperties.SIGNATURE_PADDING_RSA_PSS)
            .build()
        generator.initialize(spec)
        generator.generateKeyPair()
    }
    return SigningIdentity(store.getKey(alias, null) as PrivateKey, store.getCertificate(alias) as X509Certificate)
}

@Suppress("DEPRECATION")
internal fun Context.buildGame(project: Project, progress: (BuildStep) -> Unit): File {
    val builder = GameBuilder { key ->
        if (key.startsWith("projects/")) filesDir.resolve(key).inputStream() else assets.open(key)
    }
    val apk = builder.build(project, signingIdentity(), cacheDir, progress)
    try {
        val info = packageManager.getPackageArchiveInfo(apk.path, PackageManager.GET_ACTIVITIES)
        check(info?.packageName == project.config?.packageId &&
            info?.activities?.any { it.name == "dev.first2d.player.GameActivity" } == true) {
            "Android could not validate the generated game."
        }
        return apk
    } catch (error: Throwable) {
        apk.delete()
        throw error
    }
}

/** A successful signer is not sufficient: verify the document provider's bytes after closing the stream. */
internal fun Context.copyVerified(source: File, destination: Uri): String {
    val resolver = contentResolver
    val output = resolver.openOutputStream(destination, "wt") ?: error("Cannot write to this location.")
    output.use { stream -> source.inputStream().use { it.copyTo(stream) } }
    fun digest(input: InputStream): ByteArray = input.use { stream ->
        val hash = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(65536)
        while (true) {
            val count = stream.read(buffer)
            if (count < 0) break
            hash.update(buffer, 0, count)
        }
        hash.digest()
    }
    val saved = resolver.openInputStream(destination) ?: error("Cannot verify the saved document.")
    check(digest(saved).contentEquals(digest(source.inputStream()))) { "File copy incomplete. Try another destination." }
    return resolver.query(destination, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    } ?: "Verified document"
}
