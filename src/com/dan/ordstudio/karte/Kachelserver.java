package com.dan.ordstudio.karte;

import com.dan.ordstudio.Version;
import java.io.IOException;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.Executors;

/**
 * Holt Kacheln von einem Server nach dem Muster {@code https://…/{z}/{x}/{y}.png}.
 *
 * <p>Nach den Regeln von OpenStreetMap (operations.osmfoundation.org/policies/tiles) nennt jede Anfrage das Studio
 * und seine Seite als Kontakt, schickt keinen Referer und fragt bei einer abgelegten Kachel nur, ob es eine neuere
 * gibt.</p>
 */
public final class Kachelserver implements Kachelquelle {

    /** So stellt sich das Studio vor. */
    public static final String NAME = "ORD_Studio/" + Version.STUDIO + " (+https://github.com/Daniel40810/ord_studio)";
    private static final Duration FRIST = Duration.ofSeconds(20);

    private final String adresse;
    private final HttpClient http;

    public Kachelserver(String adresse) {
        this.adresse = adresse;
        HttpClient.Builder b = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL).executor(Executors.newCachedThreadPool(r -> {
                    Thread t = new Thread(r, "ordstudio-kacheln-http");
                    t.setDaemon(true);
                    return t;
                }));
        if (ProxySelector.getDefault() != null) {
            b.proxy(ProxySelector.getDefault());
        }
        http = b.build();
    }

    /** Die Adresse einer Kachel. */
    public static URI adresse(String muster, Kachelnr k) {
        return URI.create(muster.replace("{z}", Integer.toString(k.z())).replace("{x}", Integer.toString(k.x()))
                .replace("{y}", Integer.toString(k.y())));
    }

    /** Die Anfrage zu einer Kachel (auch für Prüfklassen). */
    static HttpRequest anfrage(String muster, Kachelnr k, String etag, String geaendert) {
        HttpRequest.Builder b = HttpRequest.newBuilder(adresse(muster, k)).timeout(FRIST).header("User-Agent", NAME)
                .header("Accept", "image/png,image/*;q=0.8").GET();
        if (etag != null) {
            b.header("If-None-Match", etag);
        }
        if (geaendert != null) {
            b.header("If-Modified-Since", geaendert);
        }
        return b.build();
    }

    @Override
    public Antwort holen(Kachelnr k, String etag, String geaendert) throws IOException {
        try {
            HttpResponse<byte[]> r = http.send(anfrage(adresse, k, etag, geaendert), HttpResponse.BodyHandlers
                    .ofByteArray());
            return new Antwort(r.statusCode(), r.body(), kopf(r, "Content-Type"), kopf(r, "ETag"), kopf(r,
                    "Last-Modified"), kopf(r, "Cache-Control"), kopf(r, "Expires"), kopf(r, "Retry-After"));
        } catch (InterruptedException x) {
            Thread.currentThread().interrupt();
            throw new IOException("Laden der Karte beendet", x);
        }
    }

    private static String kopf(HttpResponse<?> r, String name) {
        return r.headers().firstValue(name).orElse(null);
    }
}
