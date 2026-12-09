package com.spiedopos.identity.infrastructure.mail;

import com.spiedopos.identity.application.port.RecoveryCodes;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class RecoveryCrypto implements RecoveryCodes {
  private final SecureRandom random = new SecureRandom();
  private final byte[] signingKey, encryptionKey;
  private final CodeMailer mailer;
  private final boolean configured;

  public RecoveryCrypto(CodeMailer mailer, @Value("${spiedo.recovery.secret:}") String secret) {
    this.mailer = mailer;
    configured = !secret.isBlank();
    byte[] root;
    try {
      root = configured ? Base64.getDecoder().decode(secret) : random.generateSeed(32);
    } catch (IllegalArgumentException ex) {
      throw new IllegalStateException(
          "RECOVERY_SECRET debe ser una clave privada Base64 de 32 bytes.");
    }
    if (root.length != 32)
      throw new IllegalStateException("RECOVERY_SECRET debe contener exactamente 32 bytes.");
    signingKey = hmac(root, "spiedo:recovery:signing");
    encryptionKey = hmac(root, "spiedo:recovery:email");
    Arrays.fill(root, (byte) 0);
  }

  public boolean ready() {
    return configured && mailer.ready();
  }

  public String generate() {
    return String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
  }

  public byte[] mac(UUID id, String purpose, String code) {
    return hmac(signingKey, id + ":" + purpose + ":" + code);
  }

  public String fingerprint(String input) {
    return HexFormat.of().formatHex(hmac(signingKey, input == null ? "unknown" : input));
  }

  private static byte[] hmac(byte[] key, String value) {
    try {
      var mac = Mac.getInstance("HmacSHA256");
      mac.init(new SecretKeySpec(key, "HmacSHA256"));
      return mac.doFinal(value.getBytes(StandardCharsets.UTF_8));
    } catch (GeneralSecurityException ex) {
      throw new IllegalStateException("No se pudo preparar la protección del código.");
    }
  }

  public byte[] encrypt(UUID id, String email, String code) {
    try {
      byte[] iv = new byte[12];
      random.nextBytes(iv);
      var cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(
          Cipher.ENCRYPT_MODE,
          new SecretKeySpec(encryptionKey, "AES"),
          new GCMParameterSpec(128, iv));
      cipher.updateAAD(id.toString().getBytes(StandardCharsets.UTF_8));
      byte[] data = cipher.doFinal((email + "\n" + code).getBytes(StandardCharsets.UTF_8));
      return ByteBuffer.allocate(iv.length + data.length).put(iv).put(data).array();
    } catch (GeneralSecurityException ex) {
      throw new IllegalStateException("No se pudo preparar el correo de recuperación.");
    }
  }

  public record Content(String email, String code) {
    @Override
    public String toString() {
      return "Content[contenido privado]";
    }
  }

  public Content decrypt(UUID id, byte[] encrypted) {
    try {
      var cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(
          Cipher.DECRYPT_MODE,
          new SecretKeySpec(encryptionKey, "AES"),
          new GCMParameterSpec(128, Arrays.copyOfRange(encrypted, 0, 12)));
      cipher.updateAAD(id.toString().getBytes(StandardCharsets.UTF_8));
      String text =
          new String(
              cipher.doFinal(Arrays.copyOfRange(encrypted, 12, encrypted.length)),
              StandardCharsets.UTF_8);
      int split = text.indexOf('\n');
      if (split < 0) throw new IllegalArgumentException();
      return new Content(text.substring(0, split), text.substring(split + 1));
    } catch (Exception ex) {
      throw new IllegalStateException("No se pudo abrir el correo protegido.");
    }
  }
}
