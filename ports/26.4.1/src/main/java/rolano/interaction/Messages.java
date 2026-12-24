package rolano.interaction;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.slf4j.LoggerFactory;

final class Messages {
    private static final String ENGLISH = "en_us";
    private static final Map<String, Map<String, String>> TRANSLATIONS = loadTranslations();

    static MutableComponent text(String locale, String key, Object... args) {
        String language = locale == null ? ENGLISH : locale.toLowerCase(Locale.ROOT);
        String english = TRANSLATIONS.getOrDefault(ENGLISH, Map.of()).getOrDefault(key, key);
        String fallback = TRANSLATIONS.getOrDefault(language, Map.of()).getOrDefault(key, english);
        return Component.translatableWithFallback(key, fallback, args);
    }

    private static Map<String, Map<String, String>> loadTranslations() {
        var languages = List.of(
                "ar_sa", "de_de", "en_us", "es_ar", "es_cl", "es_ec", "es_es", "es_mx",
                "es_uy", "es_ve", "fr_fr", "ja_jp", "pl_pl", "pt_br", "ro_ro",
                "ru_ru", "tr_tr", "uk_ua", "zh_cn");
        var translations = new HashMap<String, Map<String, String>>();
        for (String language : languages) {
            String path = "/assets/interaction/lang/" + language + ".json";
            try (var stream = Messages.class.getResourceAsStream(path)) {
                if (stream == null) continue;
                try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                    var values = new HashMap<String, String>();
                    for (var entry : JsonParser.parseReader(reader).getAsJsonObject().entrySet()) {
                        JsonElement value = entry.getValue();
                        if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) {
                            values.put(entry.getKey(), value.getAsString());
                        }
                    }
                    translations.put(language, Map.copyOf(values));
                }
            } catch (IOException | RuntimeException e) {
                LoggerFactory.getLogger("Interaction").warn("Could not read translations for {}", language, e);
            }
        }
        return Map.copyOf(translations);
    }

    private Messages() {}
}
