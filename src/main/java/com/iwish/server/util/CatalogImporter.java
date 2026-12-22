package com.iwish.server.util;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.iwish.server.db.ItemDAO;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * Import from web (the bonus of server item 2): gets products from a REST web service and saves
 * them in the catalog with source API. Fake Store API is asked first. Some networks block it, so
 * DummyJSON is the backup.
 */
public class CatalogImporter {

    // -Diwish.catalog.url=... uses another address with the same JSON as Fake Store
    private static final String FAKE_STORE =
            System.getProperty("iwish.catalog.url", "https://fakestoreapi.com/products");
    private static final String DUMMY_JSON =
            "https://dummyjson.com/products?limit=0&select=title,description,price,category,thumbnail";

    /** Both services have prices in dollars. */
    private static final BigDecimal EGP_PER_DOLLAR = new BigDecimal("50");
    private static final int MAX_PER_CATEGORY = 6;
    private static final int MAX_IMAGE_BYTES = 2_000_000;

    /** Their categories and ours. A category that is not here is skipped (cars, groceries...). */
    private static final Map<String, String> CATEGORIES = Map.ofEntries(
            Map.entry("electronics", "TECH"),
            Map.entry("men's clothing", "FASHION"),
            Map.entry("women's clothing", "FASHION"),
            Map.entry("jewelery", "FASHION"),
            Map.entry("mobile-accessories", "TECH"),
            Map.entry("home-decoration", "HOME"),
            Map.entry("kitchen-accessories", "HOME"),
            Map.entry("womens-bags", "FASHION"),
            Map.entry("sports-accessories", "OTHER"));

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    private final ItemDAO items = new ItemDAO();

    /** What the Catalog screen shows after an import. */
    public record Result(int added, int skipped, String service) {
    }

    private record NewItem(String sourceId, String name, String description, String category,
                           BigDecimal price, CompletableFuture<String> picture) {
    }

    /** Runs on a worker thread. Throws IOException when no service answers. */
    public Result importAll() throws IOException, InterruptedException, SQLException {
        String service = "fakestore";
        JsonArray products;
        try {
            products = getProducts(FAKE_STORE);
        } catch (IOException | RuntimeException e) {
            ServerLog.warn("Import: Fake Store API did not answer (" + e + "), trying DummyJSON");
            service = "dummyjson";
            try {
                products = getProducts(DUMMY_JSON);
            } catch (RuntimeException bad) {
                throw new IOException("The web service sent something we can't read", bad);
            }
        }

        Set<String> known = items.importedIds();
        Map<String, Integer> perCategory = new HashMap<>();
        List<NewItem> fresh = new ArrayList<>();
        int skipped = 0;
        for (JsonElement element : products) {
            try {
                JsonObject product = element.getAsJsonObject();
                String theirs = product.get("category").getAsString();
                String category = CATEGORIES.get(theirs);
                if (category == null || perCategory.merge(theirs, 1, Integer::sum) > MAX_PER_CATEGORY) {
                    continue;
                }
                String sourceId = service + "-" + product.get("id").getAsInt();
                if (known.contains(sourceId)) {
                    skipped++;
                    continue;
                }
                String name = cut(product.get("title").getAsString(), 150);
                String description = cut(product.get("description").getAsString(), 1000);
                BigDecimal price = product.get("price").getAsBigDecimal().multiply(EGP_PER_DOLLAR)
                        .setScale(0, RoundingMode.HALF_UP).max(BigDecimal.ONE);
                fresh.add(new NewItem(sourceId, name, description, category, price,
                        savePicture(sourceId, pictureUrl(product, name))));
            } catch (RuntimeException e) {
                ServerLog.warn("Import: skipped a product we can't read (" + e + ")");
            }
        }
        int added = 0;
        for (NewItem item : fresh) {
            String picture = item.picture().join(); // all of them are downloading at the same time
            if (items.addImported(item.name(), item.description(), item.category(), item.price(),
                    picture, item.sourceId()).ok) {
                added++;
            }
        }
        ServerLog.info("Import from " + service + ": " + added + " added, " + skipped + " already there");
        return new Result(added, skipped, "fakestore".equals(service) ? "Fake Store" : "DummyJSON");
    }

    private JsonArray getProducts(String url) throws IOException, InterruptedException {
        HttpResponse<String> reply = http.send(request(url), HttpResponse.BodyHandlers.ofString());
        if (reply.statusCode() != 200) {
            throw new IOException("HTTP " + reply.statusCode());
        }
        // Fake Store sends the array itself, DummyJSON puts it in "products"
        JsonElement root = JsonParser.parseString(reply.body());
        return root.isJsonArray() ? root.getAsJsonArray() : root.getAsJsonObject().getAsJsonArray("products");
    }

    private static HttpRequest request(String url) {
        return HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(10)).build();
    }

    // DummyJSON gives .webp files, which JavaFX can't show. The same pictures are there as .png too.
    private static String pictureUrl(JsonObject product, String title) {
        if (product.has("image")) {
            return product.get("image").getAsString();
        }
        String path = product.get("category").getAsString() + "/" + title;
        return "https://cdn.dummyjson.com/products/images/" + path.replace(" ", "%20") + "/thumbnail.png";
    }

    /** Saves the picture in data/images. Gives null when there is none, the item is still added. */
    private CompletableFuture<String> savePicture(String sourceId, String url) {
        HttpRequest request;
        try {
            request = request(url);
        } catch (IllegalArgumentException e) {
            return CompletableFuture.completedFuture(null); // not a valid address
        }
        return http.sendAsync(request, HttpResponse.BodyHandlers.ofByteArray()).thenApply(reply -> {
            byte[] bytes = reply.body();
            String type = reply.statusCode() == 200 && bytes.length <= MAX_IMAGE_BYTES ? typeOf(bytes) : null;
            if (type == null) {
                return null;
            }
            try {
                Path folder = Paths.get("data", "images");
                Files.createDirectories(folder);
                Files.write(folder.resolve(sourceId + type), bytes);
                return "data/images/" + sourceId + type;
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }).exceptionally(e -> {
            ServerLog.warn("Import: no picture for " + sourceId + " (" + e.getMessage() + ")");
            return null;
        });
    }

    // Looks at the first bytes, so only real PNG and JPG files are saved
    private static String typeOf(byte[] b) {
        if (b.length > 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') {
            return ".png";
        }
        if (b.length > 8 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8) {
            return ".jpg";
        }
        return null;
    }

    private static String cut(String text, int max) {
        String clean = text.trim();
        return clean.length() <= max ? clean : clean.substring(0, max);
    }
}
