package com.iwish.server.util;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Iterator;
import java.util.UUID;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

/** The catalog pictures the admin picks. They are kept in data/images, next to the imported ones. */
public final class CatalogPictures {

    private static final int MAX_SIDE = 600; // big photos are made smaller, clients get them over the socket
    private static final long MAX_FILE_BYTES = 20_000_000;

    private CatalogPictures() {
    }

    /**
     * Saves a copy of the picture and gives its image_path. The name is always new, because the
     * clients keep the pictures they already loaded by path.
     */
    public static String save(File file) throws IOException {
        if (file.length() > MAX_FILE_BYTES) {
            throw new IOException("The picture can be at most 20 MB.");
        }
        BufferedImage picture = shrink(read(file));
        String type = picture.getColorModel().hasAlpha() ? "png" : "jpg";
        Path folder = Paths.get("data", "images");
        Files.createDirectories(folder);
        String name = "admin-" + UUID.randomUUID() + "." + type;
        if (!ImageIO.write(picture, type, folder.resolve(name).toFile())) {
            throw new IOException("The picture could not be saved.");
        }
        return "data/images/" + name;
    }

    /** Deletes a picture that no item uses any more. The ones inside the JAR are never touched. */
    public static void delete(String imagePath) {
        if (imagePath == null || !imagePath.matches("data/images/[a-z0-9-]+\\.(png|jpg)")) {
            return;
        }
        try {
            Files.deleteIfExists(Paths.get(imagePath));
        } catch (IOException e) {
            ServerLog.warn("Could not delete " + imagePath + ": " + e.getMessage());
        }
    }

    private static BufferedImage read(File file) throws IOException {
        try (ImageInputStream in = ImageIO.createImageInputStream(file)) {
            Iterator<ImageReader> readers = in == null ? null : ImageIO.getImageReaders(in);
            if (readers == null || !readers.hasNext()) {
                throw new IOException("Use a PNG or JPG picture.");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(in);
                // A phone photo is read with fewer pixels, so it doesn't fill the memory
                int side = Math.max(reader.getWidth(0), reader.getHeight(0));
                int step = Math.max(1, side / (MAX_SIDE * 2));
                ImageReadParam param = reader.getDefaultReadParam();
                param.setSourceSubsampling(step, step, 0, 0);
                return reader.read(0, param);
            } finally {
                reader.dispose();
            }
        }
    }

    private static BufferedImage shrink(BufferedImage from) {
        double scale = Math.min(1.0, (double) MAX_SIDE / Math.max(from.getWidth(), from.getHeight()));
        int width = Math.max(1, (int) Math.round(from.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(from.getHeight() * scale));
        BufferedImage to = new BufferedImage(width, height, from.getColorModel().hasAlpha()
                ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        Graphics2D g = to.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(from, 0, 0, width, height, null);
        g.dispose();
        return to;
    }
}
