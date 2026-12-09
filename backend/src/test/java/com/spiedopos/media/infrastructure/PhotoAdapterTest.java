package com.spiedopos.media.infrastructure;

import static org.assertj.core.api.Assertions.*;

import com.spiedopos.platform.api.BusinessException;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.*;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class PhotoAdapterTest {
  @Test
  void appliesPhoneOrientationBeforeRemovingExif() throws Exception {
    var source = new BufferedImage(120, 60, BufferedImage.TYPE_INT_RGB);
    try (var jpeg = new ByteArrayOutputStream();
        var upload = new ByteArrayOutputStream()) {
      ImageIO.write(source, "jpg", jpeg);
      byte[] original = jpeg.toByteArray();
      var exif = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN);
      exif.put(new byte[] {'E', 'x', 'i', 'f', 0, 0, 'I', 'I'})
          .putShort((short) 42)
          .putInt(8)
          .putShort((short) 1)
          .putShort((short) 274)
          .putShort((short) 3)
          .putInt(1)
          .putShort((short) 6)
          .putShort((short) 0)
          .putInt(0);
      upload.write(original, 0, 2);
      upload.write(new byte[] {(byte) 255, (byte) 225, 0, 34});
      upload.write(exif.array());
      upload.write(original, 2, original.length - 2);
      byte[] normalized = PhotoAdapter.normalize(upload.toByteArray());
      var result = ImageIO.read(new ByteArrayInputStream(normalized));
      assertThat(result.getWidth()).isEqualTo(60);
      assertThat(result.getHeight()).isEqualTo(120);
      assertThat(new String(normalized, java.nio.charset.StandardCharsets.ISO_8859_1))
          .doesNotContain("Exif");
    }
  }

  @Test
  void rejectsOversizedDimensionsAndDisguisedFiles() throws Exception {
    var source = new BufferedImage(8001, 1, BufferedImage.TYPE_INT_RGB);
    try (var out = new ByteArrayOutputStream()) {
      ImageIO.write(source, "png", out);
      assertThatThrownBy(() -> PhotoAdapter.normalize(out.toByteArray()))
          .isInstanceOf(BusinessException.class);
    }
    assertThatThrownBy(() -> PhotoAdapter.normalize("<html>not a photo</html>".getBytes()))
        .isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> PhotoAdapter.normalize(new byte[5 * 1024 * 1024 + 1]))
        .isInstanceOf(BusinessException.class);
  }
}
