package com.affiliatelink.affiliate.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Base64;
import java.util.HexFormat;

@Component
public class ClickIpHasher {

    private static final String ALGORITHM = "HmacSHA256";

    private final SecretKeySpec key;

    public ClickIpHasher(@Value("${AFFILIATE_CLICK_IP_HASH_SECRET}") String secrectBase64) {
        byte[] keyBytes = Base64.getDecoder().decode(secrectBase64);
        if (keyBytes.length < 32) {
            throw new IllegalArgumentException("La clé HMAC doit faire au moins 32 octets.");
        }

        this.key = new SecretKeySpec(keyBytes, ALGORITHM);
    }


    public String hash(String linkCode, String ipAddress) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(key);

            byte[] input = (linkCode + "|" + ipAddress)
                    .getBytes(StandardCharsets.UTF_8);

            return HexFormat.of().formatHex(mac.doFinal(input));
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException(
                    "Impossible de calculer l'empreinte du clic.", exception);
        }
    }
}
