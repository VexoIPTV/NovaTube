import com.android.apksig.ApkSigner;
import com.android.apksig.ApkVerifier;
import java.io.*;
import java.security.*;
import java.security.cert.*;
import java.util.*;

public class Resign {
    public static void main(String[] a) throws Exception {
        if (a[0].equals("verify")) {
            ApkVerifier.Result r = new ApkVerifier.Builder(new File(a[1])).build().verify();
            System.out.println("verified=" + r.isVerified() + " v1=" + r.isVerifiedUsingV1Scheme() + " v2=" + r.isVerifiedUsingV2Scheme() + " v3=" + r.isVerifiedUsingV3Scheme());
            for (X509Certificate c : r.getSignerCertificates()) {
                byte[] d = MessageDigest.getInstance("SHA-256").digest(c.getEncoded());
                StringBuilder sb = new StringBuilder();
                for (byte b : d) sb.append(String.format("%02X", b));
                System.out.println("cert-sha256=" + sb);
            }
            for (ApkVerifier.IssueWithParams e : r.getErrors()) System.out.println("ERROR " + e);
            return;
        }
        String pw = new String(java.nio.file.Files.readAllBytes(new File(a[1]).toPath())).trim();
        KeyStore ks = KeyStore.getInstance(new File(a[0]), pw.toCharArray());
        PrivateKey key = (PrivateKey) ks.getKey("nova", pw.toCharArray());
        List<X509Certificate> chain = new ArrayList<>();
        for (java.security.cert.Certificate c : ks.getCertificateChain("nova")) chain.add((X509Certificate) c);
        ApkSigner.SignerConfig cfg = new ApkSigner.SignerConfig.Builder("nova", key, chain).build();
        new ApkSigner.Builder(Collections.singletonList(cfg))
            .setInputApk(new File(a[2])).setOutputApk(new File(a[3]))
            .setMinSdkVersion(23)
            .setV1SigningEnabled(true).setV2SigningEnabled(true).setV3SigningEnabled(true)
            .setAlignmentPreserved(true)
            .build().sign();
    }
}
