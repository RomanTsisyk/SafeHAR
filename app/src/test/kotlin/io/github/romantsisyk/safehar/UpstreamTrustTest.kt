package io.github.romantsisyk.safehar

import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class UpstreamTrustTest {
    private fun read(bytes: ByteArray) =
        CertificateFactory.getInstance("X.509").generateCertificates(ByteArrayInputStream(bytes)).filterIsInstance<X509Certificate>()

    @Test
    fun bundleKeepsTheUserCaAndThePublicRoots() {
        val dir = Files.createTempDirectory("tr-trust")
        val roots = UpstreamTrust.publicRoots()
        assertTrue(roots.size > 50, "the Java runtime has public roots, found ${roots.size}")
        val company = roots.first()

        // DER input (a .cer file)
        val der = dir.resolve("company.cer").also { Files.write(it, company.encoded) }
        val out = UpstreamTrust.bundle(der, dir.resolve("a/upstream-trust.pem"))
        val certs = read(Files.readAllBytes(out))
        assertEquals(company, certs.first(), "the user's CA comes first")
        assertEquals(roots.size, certs.size, "public roots kept, no duplicate of the user's CA")

        // PEM input with two certificates
        val pem = dir.resolve("chain.pem")
        Files.writeString(pem, Files.readString(out).split("-----END CERTIFICATE-----\n").take(2).joinToString("") { "$it-----END CERTIFICATE-----\n" })
        val out2 = UpstreamTrust.bundle(pem, dir.resolve("b.pem"))
        assertEquals(roots.size, read(Files.readAllBytes(out2)).size)
    }

    @Test
    fun aFileWithoutCertificatesIsAClearError() {
        val bad = Files.createTempFile("tr-bad", ".pem").also { Files.writeString(it, "not a certificate") }
        val e = assertFailsWith<IllegalArgumentException> { UpstreamTrust.bundle(bad, bad.resolveSibling("x.pem")) }
        assertTrue(e.message!!.contains("CA file"))
    }
}
