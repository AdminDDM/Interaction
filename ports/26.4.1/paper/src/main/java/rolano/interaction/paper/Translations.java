package rolano.interaction.paper;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.configuration.file.YamlConfiguration;

final class Translations {
    private final Map<String, Map<String, String>> translations = new HashMap<>();

    Translations(Logger log) {
        var languages = List.of("ar_sa", "de_de", "en_us", "es_ar", "es_cl", "es_ec", "es_es", "es_mx",
                "es_uy", "es_ve", "fr_fr", "ja_jp", "pl_pl", "pt_br", "ro_ro", "ru_ru", "tr_tr", "uk_ua", "zh_cn");
        for (String code : languages) {
            try (var stream = Translations.class.getResourceAsStream("/assets/interaction/lang/" + code + ".json")) {
                if (stream == null) continue;
                try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                    var config = new YamlConfiguration();
                    config.options().pathSeparator((char) 31);
                    config.load(reader);
                    var values = new HashMap<String, String>();
                    for (String key : config.getKeys(false)) {
                        if (config.isString(key)) values.put(key, config.getString(key));
                    }
                    translations.put(code, Map.copyOf(values));
                }
            } catch (IOException | org.bukkit.configuration.InvalidConfigurationException | RuntimeException e) {
                log.warning("Could not read interaction translations for " + code);
            }
        }
    }

    Component text(Locale locale, String key, Component... args) {
        String language = locale == null ? "en_us" : locale.toString().toLowerCase(Locale.ROOT);
        String english = translations.getOrDefault("en_us", Map.of()).getOrDefault(key, key);
        String fallback = translations.getOrDefault(language, Map.of()).getOrDefault(key, english);
        return Component.translatable(key, fallback, args);
    }
}
