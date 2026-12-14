import java.nio.file.Path;
import java.security.*;
import java.util.Base64;
import java.util.HexFormat;

/** 使用发布密钥签名并回验，标准输入仅接收清单正文。 */
class SignManifest {
    public static void main(String[] args) throws Exception {
        var env = System.getenv();
        var store = KeyStore.getInstance(Path.of(env.get("XMUSIC_RELEASE_KEYSTORE_PATH")).toFile(),
                env.get("ANDROID_KEYSTORE_PASSWORD").toCharArray());
        var alias = env.get("ANDROID_KEY_ALIAS");
        var key = store.getCertificate(alias).getPublicKey();
        var digest = MessageDigest.getInstance("SHA-256").digest(key.getEncoded());
        if (!HexFormat.of().formatHex(digest).equals("96bbd57a2ab3de9b7b06a0dc79dcd03b7b407012154ab58a56ec249467dff67a")) {
            throw new InvalidKeyException("签名公钥与客户端不匹配");
        }
        var signer = Signature.getInstance("SHA256withRSA");
        var payload = System.in.readAllBytes();
        var prefix = "XMusic-update-v1\n".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        signer.initSign((PrivateKey) store.getKey(alias, env.get("ANDROID_KEY_PASSWORD").toCharArray()));
        signer.update(prefix);
        signer.update(payload);
        var signature = signer.sign();
        signer.initVerify(key);
        signer.update(prefix);
        signer.update(payload);
        if (!signer.verify(signature)) throw new SignatureException("清单回验失败");
        System.out.print(Base64.getEncoder().encodeToString(signature));
    }
}
