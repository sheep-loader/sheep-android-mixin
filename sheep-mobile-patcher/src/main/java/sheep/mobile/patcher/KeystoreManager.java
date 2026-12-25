package sheep.mobile.patcher;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Properties;

/** Loads or generates the patcher's own signing keystore (never a bundled public testkey by default). */
final class KeystoreManager {
    static final String DEFAULT_ALIAS = "sheep-mobile";

    static final class SigningKey {
        final String alias;
        final PrivateKey privateKey;
        final List<X509Certificate> certificates;
        final File keystoreFile;

        SigningKey(String alias, PrivateKey privateKey, List<X509Certificate> certificates, File keystoreFile) {
            this.alias = alias;
            this.privateKey = privateKey;
            this.certificates = certificates;
            this.keystoreFile = keystoreFile;
        }
    }

    private KeystoreManager() {
    }

    static File defaultDir() {
        String home = System.getProperty("user.home", ".");
        return new File(home, ".sheep/mobile");
    }

    static File defaultKeystore() {
        return new File(defaultDir(), "keystore.p12");
    }

    static SigningKey loadOrCreateDefault() throws Exception {
        File dir = defaultDir();
        File ks = new File(dir, "keystore.p12");
        File propsFile = new File(dir, "keystore.properties");
        if (ks.isFile() && propsFile.isFile()) {
            Properties p = new Properties();
            try (FileInputStream in = new FileInputStream(propsFile)) {
                p.load(in);
            }
            String pass = p.getProperty("storePass");
            String alias = p.getProperty("alias", DEFAULT_ALIAS);
            if (pass != null && !pass.isEmpty()) {
                return load(ks, pass, alias);
            }
        }
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("unable to create keystore directory " + dir);
        }
        String pass = randomPassword();
        String alias = DEFAULT_ALIAS;
        generate(ks, pass, alias);
        Properties p = new Properties();
        p.setProperty("storePass", pass);
        p.setProperty("alias", alias);
        try (Writer w = new OutputStreamWriter(new FileOutputStream(propsFile), StandardCharsets.UTF_8)) {
            p.store(w, "sheep mobile patcher signing key - keep this file to install updates over patched APKs");
        }
        try {
            java.nio.file.Files.setPosixFilePermissions(propsFile.toPath(),
                    java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"));
        } catch (Throwable ignored) {
        }
        return load(ks, pass, alias);
    }

    private static String randomPassword() {
        String chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789";
        SecureRandom rnd = new SecureRandom();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 28; i++) {
            sb.append(chars.charAt(rnd.nextInt(chars.length())));
        }
        return sb.toString();
    }

    static void generate(File keystore, String storePass, String alias) throws Exception {
        File keytool = findKeytool();
        List<String> cmd = new ArrayList<String>();
        cmd.add(keytool.getAbsolutePath());
        cmd.add("-genkeypair");
        cmd.add("-keystore"); cmd.add(keystore.getAbsolutePath());
        cmd.add("-storetype"); cmd.add("PKCS12");
        cmd.add("-storepass"); cmd.add(storePass);
        cmd.add("-keypass"); cmd.add(storePass);
        cmd.add("-alias"); cmd.add(alias);
        cmd.add("-keyalg"); cmd.add("RSA");
        cmd.add("-keysize"); cmd.add("2048");
        cmd.add("-validity"); cmd.add("10000");
        cmd.add("-dname"); cmd.add("CN=Sheep Mobile Patcher, OU=Sheep, O=Sheep, C=CN");
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectErrorStream(true);
        Process p = pb.start();
        byte[] out = readAll(p.getInputStream());
        int code = p.waitFor();
        if (code != 0) {
            throw new IOException("keytool failed (" + code + "): " + new String(out, StandardCharsets.UTF_8).trim());
        }
    }

    static SigningKey load(File keystore, String storePass, String alias) throws Exception {
        KeyStore keyStore;
        String lower = keystore.getName().toLowerCase();
        if (lower.endsWith(".p12") || lower.endsWith(".pfx") || lower.endsWith(".pkcs12")) {
            keyStore = KeyStore.getInstance("PKCS12");
        } else {
            keyStore = KeyStore.getInstance(KeyStore.getDefaultType());
        }
        try (FileInputStream in = new FileInputStream(keystore)) {
            keyStore.load(in, storePass.toCharArray());
        }
        String useAlias = alias;
        if (useAlias == null || useAlias.isEmpty()) {
            Enumeration<String> aliases = keyStore.aliases();
            while (aliases.hasMoreElements()) {
                String a = aliases.nextElement();
                if (keyStore.isKeyEntry(a)) {
                    useAlias = a;
                    break;
                }
            }
        }
        if (useAlias == null) {
            throw new IOException("no private key entry found in keystore " + keystore);
        }
        java.security.Key key = keyStore.getKey(useAlias, storePass.toCharArray());
        if (!(key instanceof PrivateKey)) {
            throw new IOException("alias '" + useAlias + "' is not a private key in " + keystore);
        }
        Certificate[] chain = keyStore.getCertificateChain(useAlias);
        if (chain == null || chain.length == 0) {
            Certificate c = keyStore.getCertificate(useAlias);
            chain = c == null ? new Certificate[0] : new Certificate[]{c};
        }
        List<X509Certificate> certs = new ArrayList<X509Certificate>();
        for (Certificate c : chain) {
            if (c instanceof X509Certificate) {
                certs.add((X509Certificate) c);
            }
        }
        if (certs.isEmpty()) {
            throw new IOException("no X.509 certificate for alias '" + useAlias + "'");
        }
        return new SigningKey(useAlias, (PrivateKey) key, certs, keystore);
    }

    private static File findKeytool() throws IOException {
        String exe = isWindows() ? "keytool.exe" : "keytool";
        File home = new File(System.getProperty("java.home", "."), "bin/" + exe);
        if (home.isFile()) {
            return home;
        }
        String path = System.getenv("PATH");
        if (path != null) {
            for (String dir : path.split(File.pathSeparator)) {
                File f = new File(dir, exe);
                if (f.isFile()) {
                    return f;
                }
            }
        }
        throw new IOException("keytool not found (install a JDK or pass --ks)");
    }

    static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase().contains("win");
    }

    private static byte[] readAll(java.io.InputStream in) throws IOException {
        try (java.io.InputStream src = in) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = src.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        }
    }
}
