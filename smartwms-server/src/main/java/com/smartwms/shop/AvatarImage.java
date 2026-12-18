package com.smartwms.shop;

import com.smartwms.common.Rule;
import java.io.*;
import java.util.Base64;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;

public final class AvatarImage {

  private static final String PREFIX = "data:image/jpeg;base64,";

  public static String url(byte[] jpeg) {
    return PREFIX + Base64.getEncoder().encodeToString(jpeg);
  }

  public static byte[] validate(String url) {
    Rule.check(url.startsWith(PREFIX), "头像格式不正确");
    var reader = ImageIO.getImageReadersByFormatName("JPEG").next();
    try {
      byte[] data = Base64.getDecoder().decode(url.substring(PREFIX.length()));
      try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(data))) {
        reader.setInput(input);
        Rule.check(reader.getWidth(0) == 320 && reader.getHeight(0) == 320, "请重新裁剪头像");
        var output = new ByteArrayOutputStream();
        // Re-encode decoded pixels only. Never serve client-supplied files or metadata.
        Rule.check(ImageIO.write(reader.read(0), "jpeg", output), "无法保存头像");
        return output.toByteArray();
      }
    } catch (IOException | IllegalArgumentException error) {
      throw new Rule(400, "头像文件无效，请重新选择");
    } finally {
      reader.dispose();
    }
  }
}
