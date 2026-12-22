
package com.iwish.server.handler;

import com.iwish.server.net.ClientHandler;
import com.iwish.server.net.Message;
import com.iwish.server.net.Protocol;
import com.iwish.server.net.RequestRouter;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

public class ImageHandler {

    public void registerAll(RequestRouter router) {
        router.register(Protocol.GET_IMAGE, this::getImage);
    }

    static class ImageData {
        String imagePath;
    }

    private String getImage(Message request, ClientHandler client) {
        int id = request.getId() == null ? 0 : request.getId();

        ImageData data = request.getData(ImageData.class);

        if (data == null || data.imagePath == null || data.imagePath.isBlank()) {
            return Message.error(id, Protocol.INVALID_DATA).toLine();
        }

        // Only allow images from the application's image resources, and the ones in
        // data/images (imported, or picked by the admin).
        String path = data.imagePath;
        boolean saved = path.matches("data/images/[a-z0-9-]+\\.(png|jpg)");

        if (!saved && !path.matches("/com/iwish/server/images/[a-zA-Z0-9_-]+\\.png")) {
            return Message.error(id, Protocol.INVALID_DATA).toLine();
        }

        try (InputStream input = saved ? openFile(path) : ImageHandler.class.getResourceAsStream(path)) {

            if (input == null) {
                return Message.error(id, Protocol.NOT_FOUND).toLine();
            }

            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int bytesRead;

            while ((bytesRead = input.read(buffer)) != -1) {
                output.write(buffer, 0, bytesRead);
            }

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("bytes", Base64.getEncoder().encodeToString(output.toByteArray()));

            return Message.ok(id, result).toLine();

        } catch (IOException e) {
            e.printStackTrace();
            return Message.error(id, Protocol.SERVER_ERROR).toLine();
        }
    }

    // Null when the file is not there, like getResourceAsStream
    private static InputStream openFile(String path) throws IOException {
        Path file = Paths.get(path);
        return Files.isRegularFile(file) ? Files.newInputStream(file) : null;
    }
}
