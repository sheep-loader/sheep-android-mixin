package sheep.mobile.patcher;

import com.android.apksig.ApkSigner;

import java.io.File;
import java.security.MessageDigest;
import java.util.Collections;

/** APK Signature Scheme v2 signing through apksig (minSdk 26; v1 is not required on Android 8+). */
final class ApkSignerHelper {
    private ApkSignerHelper() {
    }

    static void sign(File unsignedApk, File signedApk, KeystoreManager.SigningKey key) throws Exception {
        ApkSigner.SignerConfig signer = new ApkSigner.SignerConfig.Builder(
                key.alias, key.privateKey, key.certificates).build();
        ApkSigner signerTool = new ApkSigner.Builder(Collections.singletonList(signer))
                .setInputApk(unsignedApk)
                .setOutputApk(signedApk)
                .setV1SigningEnabled(false)
                .setV2SigningEnabled(true)
                .setV3SigningEnabled(false)
                .setV4SigningEnabled(false)
                .setMinSdkVersion(26)
                .setAlignmentPreserved(true)
                .setCreatedBy("sheep-mobile-patcher")
                .build();
        signerTool.sign();
    }

    static String certificateSha256(KeystoreManager.SigningKey key) throws Exception {
        byte[] enc = key.certificates.get(0).getEncoded();
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(enc);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < digest.length; i++) {
            if (i > 0) {
                sb.append(':');
            }
            sb.append(String.format("%02X", digest[i] & 0xFF));
        }
        return sb.toString();
    }
}
