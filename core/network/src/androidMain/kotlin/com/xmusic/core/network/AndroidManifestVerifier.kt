package com.xmusic.core.network

import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/** 公钥取自 XMusic 正式版签名证书，不信任清单或代理下发的公钥。 */
object AndroidManifestVerifier : ManifestVerifier {
    private const val PUBLIC_KEY = "MIIBojANBgkqhkiG9w0BAQEFAAOCAY8AMIIBigKCAYEAkkBdzQbACV/i26m6uAD0T+os4m34R33XFLHct3Yv79TqqeIbfAME5y9hMRGULTvPLHyopPoSeP2WtPN9GlCzPuiX8N9AOWxD5qkc/v66Kkz8JVb9LAr2lw4C4Y2CFx3Q9oqIfKeDGbEMAHoTls9Dm5NGc7UkXmuniPwdes5qVASY4SRUWj44mDmDt1IBhZoLTxC4qrDQ7MoDynemt5aGeMkJaKbpXCaOG4yM/aUZril6cTS6sY47nuekrLb+8aF5NmUSbr1CBJOChgv66vCeKuy9xp45sxkSl13ijKiUNwR2RyatgCr4tA40sKPXxkJKqBr53HOb+B7cdC8GjigRgjkLpknfDkNB+8JKtV+tsI0Nthkmp3S3ilI1mbFdZAdR9zvFdMcR21PqYxjDkTHq5Vyg93Ym2Cex5zPHpQM/5Wqx0xMEXj/vGejSteevOq94izH5jBVLoEkiVUvDO9WYL54iKhv7leeFGRa7k+FCDNfLUcq3F5gRx2UKogZ2ZQCtAgMBAAE="
    private val key by lazy {
        KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(PUBLIC_KEY)))
    }

    override fun verify(payload: String, signature: String): Boolean = try {
        Signature.getInstance("SHA256withRSA").run {
            initVerify(key)
            update("XMusic-update-v1\n".toByteArray())
            update(payload.toByteArray())
            verify(Base64.getDecoder().decode(signature))
        }
    } catch (_: GeneralSecurityException) {
        false
    } catch (_: IllegalArgumentException) {
        false
    }
}
