package com.nutrilens.auth.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nutrilens.common.exception.UnauthorizedException;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.*;

class GoogleTokenVerifierServiceTest {

    private static KeyPair rsaKeyPair;

    @BeforeAll
    static void initKeys() throws Exception {
        KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
        gen.initialize(2048);
        rsaKeyPair = gen.generateKeyPair();
    }

    @Test
    void verifyIdToken_acceptsValidRs256GoogleTokenAndRejectsMismatchedAudienceOrUnverifiedEmail() {
        GoogleTokenVerifierService verifier = new GoogleTokenVerifierService(
                new ObjectMapper(),
                "web-client-id.apps.googleusercontent.com,ios-client-id.apps.googleusercontent.com",
                "https://www.googleapis.com/oauth2/v3/certs"
        );
        verifier.putCachedKeyForTest("test-kid-1", (RSAPublicKey) rsaKeyPair.getPublic());

        String validToken = Jwts.builder()
                .header().keyId("test-kid-1").and()
                .issuer("https://accounts.google.com")
                .audience().add("web-client-id.apps.googleusercontent.com").and()
                .subject("google-sub-123456")
                .claim("email", "Alice@gmail.com")
                .claim("email_verified", true)
                .claim("name", "Alice Nguyen")
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(rsaKeyPair.getPrivate(), Jwts.SIG.RS256)
                .compact();

        GoogleTokenVerifierService.VerifiedGoogleUser verified = verifier.verifyIdToken(validToken);
        assertEquals("google-sub-123456", verified.sub());
        assertEquals("alice@gmail.com", verified.email());
        assertEquals("Alice Nguyen", verified.fullName());

        // Audience mismatch -> UnauthorizedException
        String wrongAudToken = Jwts.builder()
                .header().keyId("test-kid-1").and()
                .issuer("https://accounts.google.com")
                .audience().add("evil-other-app.apps.googleusercontent.com").and()
                .subject("google-sub-123456")
                .claim("email", "alice@gmail.com")
                .claim("email_verified", true)
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(rsaKeyPair.getPrivate(), Jwts.SIG.RS256)
                .compact();
        assertThrows(UnauthorizedException.class, () -> verifier.verifyIdToken(wrongAudToken));

        // Unverified email -> UnauthorizedException
        String unverifiedEmailToken = Jwts.builder()
                .header().keyId("test-kid-1").and()
                .issuer("https://accounts.google.com")
                .audience().add("ios-client-id.apps.googleusercontent.com").and()
                .subject("google-sub-999")
                .claim("email", "bob@gmail.com")
                .claim("email_verified", false)
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(rsaKeyPair.getPrivate(), Jwts.SIG.RS256)
                .compact();
        assertThrows(UnauthorizedException.class, () -> verifier.verifyIdToken(unverifiedEmailToken));
    }
}
