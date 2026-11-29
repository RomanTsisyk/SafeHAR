package io.github.romantsisyk.safehar

import java.nio.file.Files
import java.nio.file.Path
import java.security.KeyStore
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Base64
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * mitmproxy's ssl_verify_upstream_trusted_ca REPLACES its public root list: with only a company CA in it,
 * every public server (analytics, CDNs, push) fails with "unable to get local issuer certificate".
 * So the file given to mitmproxy holds the user's CA certificates plus the public roots of this Java runtime.
 */
object UpstreamTrust {
    /** Writes the bundle to [into] and returns it. [userCa] can be PEM (one or more certificates) or DER. */
    fun bundle(userCa: Path, into: Path): Path {
        val own = runCatching {
            Files.newInputStream(userCa).use { CertificateFactory.getInstance("X.509").generateCertificates(it) }
                .filterIsInstance<X509Certificate>()
        }.getOrElse { throw IllegalArgumentException("CA file $userCa: ${it.message}", it) }
        require(own.isNotEmpty()) { "CA file $userCa holds no certificate" }
        val pem = StringBuilder()
        (own + publicRoots()).distinctBy { it.encoded.contentHashCode() to it.subjectX500Principal }.forEach { pem.append(toPem(it)) }
        Files.createDirectories(into.parent)
        Files.writeString(into, pem)
        Paths.ownerOnly(into)
        return into
    }

    fun publicRoots(): List<X509Certificate> {
        val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        tmf.init(null as KeyStore?)
        return tmf.trustManagers.filterIsInstance<X509TrustManager>().flatMap { it.acceptedIssuers.toList() }
    }

    private val mime = Base64.getMimeEncoder(64, "\n".toByteArray())

    private fun toPem(c: X509Certificate) =
        "-----BEGIN CERTIFICATE-----\n" + mime.encodeToString(c.encoded) + "\n-----END CERTIFICATE-----\n"
}
