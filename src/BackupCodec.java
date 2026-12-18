package local.lstn;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.*;

final class BackupCodec {
  static final byte[] HEADER = "LSTN16G1".getBytes(StandardCharsets.US_ASCII);
  static final int LIMIT = 16 * 1024 * 1024;

  static byte[] crypt(byte[] data, char[] password, boolean encrypt) throws Exception {
    byte[] prefix = new byte[36];
    if (encrypt) {
      new SecureRandom().nextBytes(prefix);
      System.arraycopy(HEADER, 0, prefix, 0, 8);
    } else {
      if (data.length < 52 || !Arrays.equals(HEADER, Arrays.copyOf(data, 8)))
        throw new IOException();
      System.arraycopy(data, 0, prefix, 0, 36);
    }
    PBEKeySpec spec = new PBEKeySpec(password, Arrays.copyOfRange(prefix, 8, 24), 600000, 256);
    try {
      byte[] key =
          SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
      Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(
          encrypt ? Cipher.ENCRYPT_MODE : Cipher.DECRYPT_MODE,
          new SecretKeySpec(key, "AES"),
          new GCMParameterSpec(128, prefix, 24, 12));
      Arrays.fill(key, (byte) 0);
      cipher.updateAAD(prefix);
      if (!encrypt) return cipher.doFinal(data, 36, data.length - 36);
      byte[] output = Arrays.copyOf(prefix, 36 + cipher.getOutputSize(data.length));
      cipher.doFinal(data, 0, data.length, output, 36);
      return output;
    } finally {
      spec.clearPassword();
      Arrays.fill(password, '\0');
    }
  }

  static boolean matches(Book a, Book b) {
    return a.duration == b.duration
        && a.tracks.keySet().equals(b.tracks.keySet())
        && (a.id.equals(b.id)
            || (!a.remote.isEmpty() && a.remote.equals(b.remote))
            || (!a.sources.isEmpty() && a.sources.equals(b.sources))
            || a.fallback.equalsIgnoreCase(b.fallback));
  }

  static void validate(Book x) throws IOException {
    if (x.duration <= 0
        || x.pos < 0
        || x.pos > x.duration
        || x.chapters.isEmpty()
        || x.chapters.firstKey() != 0
        || x.chapters.lastKey() > x.duration
        || x.timerStart > x.duration
        || x.timerStop > x.duration
        || !Float.isFinite(x.rate)
        || x.queued < 0
        || x.queued > Long.MAX_VALUE / 2) throw new IOException();
    for (int at : x.marks.keySet()) if (at < 0 || at > x.duration) throw new IOException();
    for (String row : x.history) {
      String[] parts = row.split("[|]", 3);
      if (parts.length != 3) throw new IOException();
      int pos = Integer.parseInt(parts[0]);
      Long.parseLong(parts[1]);
      if (pos < 0 || pos > x.duration) throw new IOException();
    }
  }
}
