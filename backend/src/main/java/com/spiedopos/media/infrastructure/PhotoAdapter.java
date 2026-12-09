package com.spiedopos.media.infrastructure;

import com.spiedopos.media.api.Photos;
import com.spiedopos.platform.api.BusinessException;
import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.UUID;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class PhotoAdapter implements Photos {
  public static final String PREFIX = "/api/v1/photos/";
  private final JdbcTemplate jdbc;

  public PhotoAdapter(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public String save(byte[] upload) {
    byte[] photo = normalize(upload);
    var id = UUID.randomUUID();
    jdbc.update("INSERT INTO catalogo_imagenes(id,contenido) VALUES(?,?)", id, photo);
    return PREFIX + id;
  }

  static byte[] normalize(byte[] upload) {
    if (upload == null || upload.length == 0 || upload.length > 5 * 1024 * 1024)
      throw BusinessException.invalid("Elige una foto JPG o PNG de hasta 5 MB.");
    try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(upload))) {
      var readers = ImageIO.getImageReaders(input);
      if (!readers.hasNext())
        throw BusinessException.invalid("No pudimos leer la foto. Elige una imagen JPG o PNG.");
      var reader = readers.next();
      try {
        String format = reader.getFormatName();
        if (!format.equalsIgnoreCase("JPEG") && !format.equalsIgnoreCase("PNG"))
          throw BusinessException.invalid("Solo se admiten fotos JPG y PNG.");
        reader.setInput(input, true, true);
        int width = reader.getWidth(0), height = reader.getHeight(0);
        if (width < 1
            || height < 1
            || width > 8000
            || height > 8000
            || (long) width * height > 16000000L)
          throw BusinessException.invalid(
              "La foto es demasiado grande. Usa una imagen de hasta 16 megapíxeles.");
        BufferedImage source = reader.read(0);
        int orientation = jpegOrientation(upload);
        int orientedWidth = orientation >= 5 ? height : width,
            orientedHeight = orientation >= 5 ? width : height;
        double factor = Math.min(1.0, 1200.0 / Math.max(width, height));
        var result =
            new BufferedImage(
                Math.max(1, (int) (orientedWidth * factor)),
                Math.max(1, (int) (orientedHeight * factor)),
                BufferedImage.TYPE_INT_RGB);
        var graphics = result.createGraphics();
        try {
          graphics.setColor(Color.WHITE);
          graphics.fillRect(0, 0, result.getWidth(), result.getHeight());
          graphics.setRenderingHint(
              RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
          graphics.scale(factor, factor);
          graphics.drawImage(source, orientation(orientation, width, height), null);
        } finally {
          graphics.dispose();
          source.flush();
        }
        try (var output = new ByteArrayOutputStream()) {
          ImageIO.write(result, "jpg", output);
          result.flush();
          if (output.size() > 2 * 1024 * 1024)
            throw BusinessException.invalid("No pudimos reducir la foto. Prueba otra imagen.");
          return output.toByteArray();
        }
      } finally {
        reader.dispose();
      }
    } catch (IOException ex) {
      throw BusinessException.invalid("La foto está dañada o incompleta. Prueba otra imagen.");
    }
  }

  private static AffineTransform orientation(int orientation, int width, int height) {
    return switch (orientation) {
      case 2 -> new AffineTransform(-1, 0, 0, 1, width, 0);
      case 3 -> new AffineTransform(-1, 0, 0, -1, width, height);
      case 4 -> new AffineTransform(1, 0, 0, -1, 0, height);
      case 5 -> new AffineTransform(0, 1, 1, 0, 0, 0);
      case 6 -> new AffineTransform(0, 1, -1, 0, height, 0);
      case 7 -> new AffineTransform(0, -1, -1, 0, height, width);
      case 8 -> new AffineTransform(0, -1, 1, 0, 0, width);
      default -> new AffineTransform();
    };
  }

  /** Lee solo la orientacion EXIF de JPEG con limites de segmento/IFD, sin conservar metadata. */
  private static int jpegOrientation(byte[] bytes) {
    if (bytes.length < 4 || (bytes[0] & 255) != 255 || (bytes[1] & 255) != 216) return 1;
    int position = 2;
    while (position + 4 <= bytes.length) {
      if ((bytes[position++] & 255) != 255) break;
      while (position < bytes.length && (bytes[position] & 255) == 255) position++;
      if (position + 3 > bytes.length) break;
      int marker = bytes[position++] & 255;
      if (marker == 218 || marker == 217) break;
      if (marker == 216 || marker == 1 || (marker >= 208 && marker <= 215)) continue;
      int length = ((bytes[position] & 255) << 8) | (bytes[position + 1] & 255);
      if (length < 2 || length > bytes.length - position) break;
      if (marker == 225
          && length >= 16
          && bytes[position + 2] == 'E'
          && bytes[position + 3] == 'x'
          && bytes[position + 4] == 'i'
          && bytes[position + 5] == 'f'
          && bytes[position + 6] == 0
          && bytes[position + 7] == 0) {
        int base = position + 8, end = position + length;
        var tiff = ByteBuffer.wrap(bytes);
        if (bytes[base] == 'I' && bytes[base + 1] == 'I') tiff.order(ByteOrder.LITTLE_ENDIAN);
        else if (bytes[base] == 'M' && bytes[base + 1] == 'M') tiff.order(ByteOrder.BIG_ENDIAN);
        else return 1;
        if (Short.toUnsignedInt(tiff.getShort(base + 2)) != 42) return 1;
        long offset = Integer.toUnsignedLong(tiff.getInt(base + 4));
        if (offset < 8 || offset > end - base - 2) return 1;
        int directory = base + (int) offset, count = Short.toUnsignedInt(tiff.getShort(directory));
        for (int n = 0; n < Math.min(count, 512); n++) {
          int entry = directory + 2 + 12 * n;
          if (entry > end - 12) return 1;
          if (Short.toUnsignedInt(tiff.getShort(entry)) == 274
              && Short.toUnsignedInt(tiff.getShort(entry + 2)) == 3
              && tiff.getInt(entry + 4) == 1) {
            int value = Short.toUnsignedInt(tiff.getShort(entry + 8));
            return value >= 1 && value <= 8 ? value : 1;
          }
        }
      }
      position += length;
    }
    return 1;
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public void discardUnused(String reference) {
    if (reference == null || !reference.startsWith(PREFIX)) return;
    UUID id;
    try {
      id = UUID.fromString(reference.substring(PREFIX.length()));
    } catch (IllegalArgumentException ex) {
      return;
    }
    jdbc.update(
        "DELETE FROM catalogo_imagenes WHERE id=? AND NOT EXISTS(SELECT 1 FROM productos WHERE imagen_url=?) AND NOT EXISTS(SELECT 1 FROM insumos WHERE imagen_url=?)",
        id,
        reference,
        reference);
  }
}
