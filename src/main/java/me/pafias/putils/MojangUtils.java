package me.pafias.putils;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;

/**
 * Blocking lookups against the Mojang API. Call from an async thread. Returns null on any failure.
 */
public final class MojangUtils {

    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    private MojangUtils() {
    }

    public static MojangPlayer getMojangPlayer(UUID uuid) {
        if (uuid == null) return null;
        return fetch("https://sessionserver.mojang.com/session/minecraft/profile/" + uuid.toString().replace("-", ""));
    }

    public static MojangPlayer getMojangPlayerByName(String name) {
        if (name == null || name.isBlank()) return null;
        return fetch("https://api.mojang.com/users/profiles/minecraft/" + name.trim());
    }

    /** Accepts either a UUID string or a player name. */
    public static MojangPlayer getMojangPlayerByInput(String input) {
        if (input == null) return null;
        try {
            return getMojangPlayer(UUID.fromString(input));
        } catch (IllegalArgumentException ignored) {
            return getMojangPlayerByName(input);
        }
    }

    /**
     * HTTP status of a name lookup: 200 = a premium account with this name exists, 404 = no such account,
     * -1 = the API could not be reached. Blocking, call from an async thread.
     */
    public static int lookupStatus(String name) {
        try {
            final HttpRequest request = HttpRequest.newBuilder(URI.create("https://api.mojang.com/users/profiles/minecraft/" + name.trim()))
                    .timeout(Duration.ofSeconds(5))
                    .GET()
                    .build();
            return CLIENT.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return -1;
        } catch (Exception ex) {
            return -1;
        }
    }

    /**
     * Signed skin textures of an account as {value, signature}, or null. Blocking, call from an async thread.
     */
    public static String[] getSignedTextures(UUID uuid) {
        if (uuid == null) return null;
        try {
            final HttpRequest request = HttpRequest.newBuilder(URI.create(
                            "https://sessionserver.mojang.com/session/minecraft/profile/" + uuid.toString().replace("-", "") + "?unsigned=false"))
                    .timeout(Duration.ofSeconds(5))
                    .GET()
                    .build();
            final HttpResponse<String> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) return null;
            final com.google.gson.JsonArray properties = JsonParser.parseString(response.body()).getAsJsonObject().getAsJsonArray("properties");
            for (com.google.gson.JsonElement element : properties) {
                final JsonObject property = element.getAsJsonObject();
                if (!"textures".equals(property.get("name").getAsString())) continue;
                if (!property.has("signature")) return null;
                return new String[]{property.get("value").getAsString(), property.get("signature").getAsString()};
            }
            return null;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return null;
        } catch (Exception ex) {
            return null;
        }
    }

    private static MojangPlayer fetch(String url) {
        try {
            final HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(5))
                    .GET()
                    .build();
            final HttpResponse<String> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) return null;
            final JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
            final String id = json.get("id").getAsString();
            final String name = json.get("name").getAsString();
            final UUID uuid = UUID.fromString(id.replaceFirst(
                    "(\\p{XDigit}{8})(\\p{XDigit}{4})(\\p{XDigit}{4})(\\p{XDigit}{4})(\\p{XDigit}+)", "$1-$2-$3-$4-$5"));
            return new MojangPlayer(uuid, name);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return null;
        } catch (Exception ex) {
            return null;
        }
    }
}
