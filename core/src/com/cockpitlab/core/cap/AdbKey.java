package com.cockpitlab.core.cap;

import com.cockpitlab.core.guard.Prefs;

import java.io.File;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.util.Base64;

/** 连车机自己 ADB 用的钥匙。第一次用时生成，存在应用私有目录里，不会进采集包。 */
final class AdbKey {
    private AdbKey() { }

    static KeyPair load(File f) throws IOException, GeneralSecurityException {
        if (f.isFile()) {
            try { return from(Base64.getMimeDecoder().decode(Prefs.read(f).trim())); }
            catch (GeneralSecurityException e) { /* 坏了就重新生成一把 */ }
            catch (RuntimeException e) { /* 同上 */ }
        }
        KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
        g.initialize(2048);
        KeyPair k = g.generateKeyPair();
        Prefs.writeAtomic(f, Base64.getEncoder().encode(k.getPrivate().getEncoded()));
        return k;
    }

    private static KeyPair from(byte[] der) throws GeneralSecurityException {
        KeyFactory kf = KeyFactory.getInstance("RSA");
        RSAPrivateCrtKey p = (RSAPrivateCrtKey) kf.generatePrivate(new PKCS8EncodedKeySpec(der));
        return new KeyPair(kf.generatePublic(new RSAPublicKeySpec(p.getModulus(), p.getPublicExponent())), p);
    }
}
