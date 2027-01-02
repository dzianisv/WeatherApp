package app.weatherapp

import java.util.Locale

// Localization (Den, 2027-01-01): the app follows the SYSTEM locale.
// Locale set = the 7 the Play listing ships (same set as StoryCam):
// en, ru, es, pt-BR, hi, id, de. Anything not translated falls back to
// English. Unit symbols (IN/DAY, MM/DAY, MPH, KM/H, CM, FT, AQI) are
// language-neutral and stay as-is in every locale. Weather condition
// descriptions come localized from OpenWeather via the lang parameter.
object Loc {
    val lang: String = Locale.getDefault().language
        .takeIf { it in setOf("ru", "es", "pt", "hi", "id", "de") } ?: "en"

    val owmLang: String get() = if (lang == "pt") "pt_br" else lang

    private val EN = mapOf(
        "app_name" to "Weather", "search_city" to "Search city", "now" to "NOW", "live" to "LIVE", "today" to "TODAY",
        "precipitation" to "PRECIPITATION", "rate" to "RATE", "chance" to "CHANCE", "type" to "TYPE",
        "snow_depth" to "SNOW DEPTH", "snow" to "SNOW", "rain" to "RAIN", "none" to "NONE",
        "wind_air" to "WIND & AIR", "wind" to "WIND", "gust" to "GUST", "visibility" to "VISIBILITY",
        "back" to "← Back", "ski_pack" to "Ski Pack",
        "ski_subtitle" to "Tahoe resorts · new snow is a 10:1 estimate from live precipitation",
        "verdict_loading" to "Loading resorts…",
        "verdict_bike" to "Warm on the mountain — mountain-bike weather.",
        "verdict_fresh" to "Good snow — fresh snow at %1\$d of %2\$d resorts.",
        "verdict_board" to "Snow on the ground — a snowboard day.",
        "verdict_cold" to "Cold and dry — no fresh snow today.",
        "resorts_error" to "Couldn't load resorts.", "retry" to "Retry",
        "tap_resort_hint" to "Tap a resort to open it as your place. Live data · OpenWeatherMap",
        "base" to "base", "wind_word" to "wind",
        "no_new_snow" to "no new snow today", "new_snow" to "≈ new snow ", "rain_today" to "rain today — ",
        "live_data" to "Live data · OpenWeatherMap",
        "onboarding_title" to "Weather where you are",
        "onboarding_body" to "Your location is used only to show local weather. Nothing is stored or shared.",
        "use_my_location" to "Use my location", "choose_city_instead" to "Choose a city instead",
        "search_a_city" to "Search a city",
        "api_key_missing" to "API key missing",
        "api_key_body" to "This build has no OpenWeather key compiled in (CI secret OPENWEATHER_API_KEY is empty). Add the key and rebuild.",
        "load_error" to "Couldn't load weather",
        "search_hint" to "Search city or place", "no_places" to "No places found. Check the spelling.",
        "use_location_row" to "⌖ Use my location",
        "imperial" to "Imperial", "metric" to "Metric",
    )
    private val RU = mapOf(
        "app_name" to "Погода", "search_city" to "Найти город", "now" to "СЕЙЧАС", "live" to "СЕЙЧАС", "today" to "СЕГОДНЯ",
        "precipitation" to "ОСАДКИ", "rate" to "СКОРОСТЬ", "chance" to "ВЕРОЯТНОСТЬ", "type" to "ТИП",
        "snow_depth" to "ГЛУБИНА СНЕГА", "snow" to "СНЕГ", "rain" to "ДОЖДЬ", "none" to "НЕТ",
        "wind_air" to "ВЕТЕР И ВОЗДУХ", "wind" to "ВЕТЕР", "gust" to "ПОРЫВЫ", "visibility" to "ВИДИМОСТЬ",
        "back" to "← Назад", "ski_pack" to "СКИ-ПАК",
        "ski_subtitle" to "Курорты Тахо · новый снег — оценка 10:1 по живым осадкам",
        "verdict_loading" to "Загрузка курортов…",
        "verdict_bike" to "Тепло в горах — погода для велосипеда.",
        "verdict_fresh" to "Хороший снег — свежий снег на %1\$d из %2\$d курортов.",
        "verdict_board" to "Снег лежит — день для сноуборда.",
        "verdict_cold" to "Холодно и сухо — свежего снега нет.",
        "resorts_error" to "Не удалось загрузить курорты.", "retry" to "Повторить",
        "tap_resort_hint" to "Нажмите на курорт, чтобы открыть его. Данные · OpenWeatherMap",
        "base" to "база", "wind_word" to "ветер",
        "no_new_snow" to "сегодня без нового снега", "new_snow" to "≈ новый снег ", "rain_today" to "сегодня дождь — ",
        "live_data" to "Живые данные · OpenWeatherMap",
        "onboarding_title" to "Погода там, где вы",
        "onboarding_body" to "Ваше местоположение используется только для показа местной погоды. Ничего не хранится и не передаётся.",
        "use_my_location" to "Использовать моё местоположение", "choose_city_instead" to "Выбрать город",
        "search_a_city" to "Найти город",
        "api_key_missing" to "Нет API-ключа",
        "api_key_body" to "В этой сборке нет ключа OpenWeather (секрет CI OPENWEATHER_API_KEY пуст). Добавьте ключ и пересоберите.",
        "load_error" to "Не удалось загрузить погоду",
        "search_hint" to "Город или место", "no_places" to "Ничего не найдено. Проверьте написание.",
        "use_location_row" to "⌖ Моё местоположение",
        "imperial" to "Фаренгейт", "metric" to "Цельсий",
    )
    private val ES = mapOf(
        "app_name" to "Tiempo", "search_city" to "Buscar ciudad", "now" to "AHORA", "live" to "EN VIVO", "today" to "HOY",
        "precipitation" to "PRECIPITACIÓN", "rate" to "TASA", "chance" to "PROBABILIDAD", "type" to "TIPO",
        "snow_depth" to "PROF. NIEVE", "snow" to "NIEVE", "rain" to "LLUVIA", "none" to "NADA",
        "wind_air" to "VIENTO Y AIRE", "wind" to "VIENTO", "gust" to "RÁFAGAS", "visibility" to "VISIBILIDAD",
        "back" to "← Atrás", "ski_pack" to "Pack de Esquí",
        "ski_subtitle" to "Estaciones de Tahoe · la nieve nueva es una estimación 10:1 de la precipitación",
        "verdict_loading" to "Cargando estaciones…",
        "verdict_bike" to "Calor en la montaña — día de bicicleta.",
        "verdict_fresh" to "Buena nieve — nieve fresca en %1\$d de %2\$d estaciones.",
        "verdict_board" to "Nieve en el suelo — día de snowboard.",
        "verdict_cold" to "Frío y seco — sin nieve fresca hoy.",
        "resorts_error" to "No se pudieron cargar las estaciones.", "retry" to "Reintentar",
        "tap_resort_hint" to "Toca una estación para abrirla como tu lugar. Datos en vivo · OpenWeatherMap",
        "base" to "base", "wind_word" to "viento",
        "no_new_snow" to "sin nieve nueva hoy", "new_snow" to "≈ nieve nueva ", "rain_today" to "lluvia hoy — ",
        "live_data" to "Datos en vivo · OpenWeatherMap",
        "onboarding_title" to "El tiempo donde estás",
        "onboarding_body" to "Tu ubicación solo se usa para mostrar el tiempo local. Nada se guarda ni se comparte.",
        "use_my_location" to "Usar mi ubicación", "choose_city_instead" to "Elegir una ciudad",
        "search_a_city" to "Buscar una ciudad",
        "api_key_missing" to "Falta la clave API",
        "api_key_body" to "Esta versión no tiene clave de OpenWeather compilada (el secreto de CI OPENWEATHER_API_KEY está vacío). Añade la clave y recompila.",
        "load_error" to "No se pudo cargar el tiempo",
        "search_hint" to "Ciudad o lugar", "no_places" to "Sin resultados. Revisa la ortografía.",
        "use_location_row" to "⌖ Usar mi ubicación",
        "imperial" to "Imperial", "metric" to "Métrico",
    )
    private val PT = mapOf(
        "app_name" to "Clima", "search_city" to "Buscar cidade", "now" to "AGORA", "live" to "AO VIVO", "today" to "HOJE",
        "precipitation" to "PRECIPITAÇÃO", "rate" to "TAXA", "chance" to "CHANCE", "type" to "TIPO",
        "snow_depth" to "PROF. DA NEVE", "snow" to "NEVE", "rain" to "CHUVA", "none" to "NENHUM",
        "wind_air" to "VENTO E AR", "wind" to "VENTO", "gust" to "RAJADAS", "visibility" to "VISIBILIDADE",
        "back" to "← Voltar", "ski_pack" to "Pacote de Esqui",
        "ski_subtitle" to "Resorts de Tahoe · neve nova é uma estimativa 10:1 da precipitação",
        "verdict_loading" to "Carregando resorts…",
        "verdict_bike" to "Quente na montanha — dia de bicicleta.",
        "verdict_fresh" to "Boa neve — neve fresca em %1\$d de %2\$d resorts.",
        "verdict_board" to "Neve no chão — dia de snowboard.",
        "verdict_cold" to "Frio e seco — sem neve fresca hoje.",
        "resorts_error" to "Não foi possível carregar os resorts.", "retry" to "Tentar de novo",
        "tap_resort_hint" to "Toque em um resort para abri-lo como seu lugar. Dados ao vivo · OpenWeatherMap",
        "base" to "base", "wind_word" to "vento",
        "no_new_snow" to "sem neve nova hoje", "new_snow" to "≈ neve nova ", "rain_today" to "chuva hoje — ",
        "live_data" to "Dados ao vivo · OpenWeatherMap",
        "onboarding_title" to "O clima onde você está",
        "onboarding_body" to "Sua localização é usada apenas para mostrar o clima local. Nada é salvo ou compartilhado.",
        "use_my_location" to "Usar minha localização", "choose_city_instead" to "Escolher uma cidade",
        "search_a_city" to "Buscar uma cidade",
        "api_key_missing" to "Chave de API ausente",
        "api_key_body" to "Esta versão não tem a chave do OpenWeather compilada (o segredo de CI OPENWEATHER_API_KEY está vazio). Adicione a chave e recompile.",
        "load_error" to "Não foi possível carregar o clima",
        "search_hint" to "Cidade ou lugar", "no_places" to "Nada encontrado. Verifique a ortografia.",
        "use_location_row" to "⌖ Usar minha localização",
        "imperial" to "Imperial", "metric" to "Métrico",
    )
    private val HI = mapOf(
        "app_name" to "मौसम", "search_city" to "शहर खोजें", "now" to "अभी", "live" to "लाइव", "today" to "आज",
        "precipitation" to "वर्षा", "rate" to "दर", "chance" to "संभावना", "type" to "प्रकार",
        "snow_depth" to "बर्फ़ की गहराई", "snow" to "बर्फ़", "rain" to "बारिश", "none" to "कोई नहीं",
        "wind_air" to "हवा और वायु", "wind" to "हवा", "gust" to "झोंके", "visibility" to "दृश्यता",
        "back" to "← वापस", "ski_pack" to "स्की पैक",
        "ski_subtitle" to "टाहो रिसॉर्ट्स · नई बर्फ़ जीवंत वर्षा से 10:1 अनुमान है",
        "verdict_loading" to "रिसॉर्ट्स लोड हो रहे हैं…",
        "verdict_bike" to "पहाड़ पर गर्मी — माउंटेन बाइक का मौसम।",
        "verdict_fresh" to "अच्छी बर्फ़ — %2\$d में से %1\$d रिसॉर्ट्स पर ताज़ा बर्फ़।",
        "verdict_board" to "ज़मीन पर बर्फ़ — स्नोबोर्ड का दिन।",
        "verdict_cold" to "ठंड और सूखा — आज ताज़ा बर्फ़ नहीं।",
        "resorts_error" to "रिसॉर्ट्स लोड नहीं हो सके।", "retry" to "फिर कोशिश करें",
        "tap_resort_hint" to "किसी रिसॉर्ट को अपनी जगह के रूप में खोलने के लिए टैप करें। लाइव डेटा · OpenWeatherMap",
        "base" to "बेस", "wind_word" to "हवा",
        "no_new_snow" to "आज नई बर्फ़ नहीं", "new_snow" to "≈ नई बर्फ़ ", "rain_today" to "आज बारिश — ",
        "live_data" to "लाइव डेटा · OpenWeatherMap",
        "onboarding_title" to "जहाँ आप हैं, वहाँ का मौसम",
        "onboarding_body" to "आपकी लोकेशन केवल स्थानीय मौसम दिखाने के लिए उपयोग होती है। कुछ भी संग्रहीत या साझा नहीं होता।",
        "use_my_location" to "मेरी लोकेशन उपयोग करें", "choose_city_instead" to "कोई शहर चुनें",
        "search_a_city" to "शहर खोजें",
        "api_key_missing" to "API कुंजी गायब है",
        "api_key_body" to "इस बिल्ड में OpenWeather कुंजी संकलित नहीं है (CI सीक्रेट OPENWEATHER_API_KEY खाली है)। कुंजी जोड़ें और फिर से बनाएँ।",
        "load_error" to "मौसम लोड नहीं हो सका",
        "search_hint" to "शहर या जगह", "no_places" to "कोई जगह नहीं मिली। वर्तनी जांचें।",
        "use_location_row" to "⌖ मेरी लोकेशन उपयोग करें",
        "imperial" to "इंपीरियल", "metric" to "मीट्रिक",
    )
    private val ID = mapOf(
        "app_name" to "Cuaca", "search_city" to "Cari kota", "now" to "SEKARANG", "live" to "LANGSUNG", "today" to "HARI INI",
        "precipitation" to "PRESIPITASI", "rate" to "LAJU", "chance" to "PELUANG", "type" to "JENIS",
        "snow_depth" to "TINGGI SALJU", "snow" to "SALJU", "rain" to "HUJAN", "none" to "TIDAK ADA",
        "wind_air" to "ANGIN & UDARA", "wind" to "ANGIN", "gust" to "HEMBUSAN", "visibility" to "JARAK PANDANG",
        "back" to "← Kembali", "ski_pack" to "Paket Ski",
        "ski_subtitle" to "Resor Tahoe · salju baru adalah perkiraan 10:1 dari presipitasi langsung",
        "verdict_loading" to "Memuat resor…",
        "verdict_bike" to "Hangat di gunung — cuaca sepeda gunung.",
        "verdict_fresh" to "Salju bagus — salju segar di %1\$d dari %2\$d resor.",
        "verdict_board" to "Salju di tanah — hari snowboard.",
        "verdict_cold" to "Dingin dan kering — tidak ada salju segar hari ini.",
        "resorts_error" to "Tidak dapat memuat resor.", "retry" to "Coba lagi",
        "tap_resort_hint" to "Ketuk resor untuk membukanya sebagai tempat Anda. Data langsung · OpenWeatherMap",
        "base" to "basis", "wind_word" to "angin",
        "no_new_snow" to "tidak ada salju baru hari ini", "new_snow" to "≈ salju baru ", "rain_today" to "hujan hari ini — ",
        "live_data" to "Data langsung · OpenWeatherMap",
        "onboarding_title" to "Cuaca di tempat Anda",
        "onboarding_body" to "Lokasi Anda hanya digunakan untuk menampilkan cuaca lokal. Tidak ada yang disimpan atau dibagikan.",
        "use_my_location" to "Gunakan lokasi saya", "choose_city_instead" to "Pilih kota saja",
        "search_a_city" to "Cari kota",
        "api_key_missing" to "Kunci API tidak ada",
        "api_key_body" to "Build ini tidak memiliki kunci OpenWeather (rahasia CI OPENWEATHER_API_KEY kosong). Tambahkan kunci dan build ulang.",
        "load_error" to "Tidak dapat memuat cuaca",
        "search_hint" to "Kota atau tempat", "no_places" to "Tidak ditemukan. Periksa ejaan.",
        "use_location_row" to "⌖ Gunakan lokasi saya",
        "imperial" to "Imperial", "metric" to "Metrik",
    )
    private val DE = mapOf(
        "app_name" to "Wetter", "search_city" to "Stadt suchen", "now" to "JETZT", "live" to "LIVE", "today" to "HEUTE",
        "precipitation" to "NIEDERSCHLAG", "rate" to "MENGE", "chance" to "CHANCE", "type" to "ART",
        "snow_depth" to "SCHNEEHÖHE", "snow" to "SCHNEE", "rain" to "REGEN", "none" to "KEINE",
        "wind_air" to "WIND & LUFT", "wind" to "WIND", "gust" to "BÖEN", "visibility" to "SICHT",
        "back" to "← Zurück", "ski_pack" to "Ski-Paket",
        "ski_subtitle" to "Tahoe-Resorts · Neuschnee ist eine 10:1-Schätzung aus dem Live-Niederschlag",
        "verdict_loading" to "Resorts werden geladen…",
        "verdict_bike" to "Warm am Berg — Mountainbike-Wetter.",
        "verdict_fresh" to "Guter Schnee — Neuschnee in %1\$d von %2\$d Resorts.",
        "verdict_board" to "Schnee am Boden — ein Snowboard-Tag.",
        "verdict_cold" to "Kalt und trocken — heute kein Neuschnee.",
        "resorts_error" to "Resorts konnten nicht geladen werden.", "retry" to "Erneut versuchen",
        "tap_resort_hint" to "Tippe auf ein Resort, um es als deinen Ort zu öffnen. Live-Daten · OpenWeatherMap",
        "base" to "Basis", "wind_word" to "Wind",
        "no_new_snow" to "heute kein Neuschnee", "new_snow" to "≈ Neuschnee ", "rain_today" to "heute Regen — ",
        "live_data" to "Live-Daten · OpenWeatherMap",
        "onboarding_title" to "Wetter, wo du bist",
        "onboarding_body" to "Dein Standort wird nur verwendet, um lokales Wetter zu zeigen. Nichts wird gespeichert oder geteilt.",
        "use_my_location" to "Meinen Standort verwenden", "choose_city_instead" to "Stattdessen eine Stadt wählen",
        "search_a_city" to "Stadt suchen",
        "api_key_missing" to "API-Schlüssel fehlt",
        "api_key_body" to "In diesem Build ist kein OpenWeather-Schlüssel kompiliert (CI-Secret OPENWEATHER_API_KEY ist leer). Schlüssel hinzufügen und neu bauen.",
        "load_error" to "Wetter konnte nicht geladen werden",
        "search_hint" to "Stadt oder Ort", "no_places" to "Keine Orte gefunden. Prüfe die Schreibweise.",
        "use_location_row" to "⌖ Meinen Standort verwenden",
        "imperial" to "Imperial", "metric" to "Metrisch",
    )
    private val ALL = mapOf("en" to EN, "ru" to RU, "es" to ES, "pt" to PT, "hi" to HI, "id" to ID, "de" to DE)

    fun s(k: String): String = ALL[lang]?.get(k) ?: EN[k] ?: k
    fun fmt(k: String, vararg a: Any): String = String.format(s(k), *a)

    // Weekday abbreviations, SUN-first (Calendar.DAY_OF_WEEK - 1).
    private val DAYS = mapOf(
        "en" to listOf("SUN", "MON", "TUE", "WED", "THU", "FRI", "SAT"),
        "ru" to listOf("ВС", "ПН", "ВТ", "СР", "ЧТ", "ПТ", "СБ"),
        "es" to listOf("DOM", "LUN", "MAR", "MIÉ", "JUE", "VIE", "SÁB"),
        "pt" to listOf("DOM", "SEG", "TER", "QUA", "QUI", "SEX", "SÁB"),
        "hi" to listOf("रवि", "सोम", "मंगल", "बुध", "गुरु", "शुक्र", "शनि"),
        "id" to listOf("MIN", "SEN", "SEL", "RAB", "KAM", "JUM", "SAB"),
        "de" to listOf("SO", "MO", "DI", "MI", "DO", "FR", "SA"),
    )
    val days: List<String> get() = DAYS[lang] ?: DAYS["en"]!!

    private val MONTHS = mapOf(
        "en" to arrayOf("JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC"),
        "ru" to arrayOf("ЯНВ", "ФЕВ", "МАР", "АПР", "МАЙ", "ИЮН", "ИЮЛ", "АВГ", "СЕН", "ОКТ", "НОЯ", "ДЕК"),
        "es" to arrayOf("ENE", "FEB", "MAR", "ABR", "MAY", "JUN", "JUL", "AGO", "SEP", "OCT", "NOV", "DIC"),
        "pt" to arrayOf("JAN", "FEV", "MAR", "ABR", "MAI", "JUN", "JUL", "AGO", "SET", "OUT", "NOV", "DEZ"),
        "hi" to arrayOf("जन", "फ़र", "मार्च", "अप्रैल", "मई", "जून", "जुलाई", "अगस्त", "सितं", "अक्टू", "नवं", "दिसं"),
        "id" to arrayOf("JAN", "FEB", "MAR", "APR", "MEI", "JUN", "JUL", "AGU", "SEP", "OKT", "NOV", "DES"),
        "de" to arrayOf("JAN", "FEB", "MÄR", "APR", "MAI", "JUN", "JUL", "AUG", "SEP", "OKT", "NOV", "DEZ"),
    )
    val months: Array<String> get() = MONTHS[lang] ?: MONTHS["en"]!!

    // Compass points, N-first clockwise (8).
    private val COMPASS = mapOf(
        "en" to listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW"),
        "ru" to listOf("С", "СВ", "В", "ЮВ", "Ю", "ЮЗ", "З", "СЗ"),
        "es" to listOf("N", "NE", "E", "SE", "S", "SO", "O", "NO"),
        "pt" to listOf("N", "NE", "L", "SE", "S", "SO", "O", "NO"),
        "hi" to listOf("उ", "उपू", "पू", "दपू", "द", "दप", "प", "उप"),
        "id" to listOf("U", "TL", "T", "TG", "S", "BD", "B", "BL"),
        "de" to listOf("N", "NO", "O", "SO", "S", "SW", "W", "NW"),
    )
    val compass: List<String> get() = COMPASS[lang] ?: COMPASS["en"]!!

    private val AQI = mapOf(
        "en" to listOf("--", "Good", "Fair", "Moderate", "Poor", "Very Poor"),
        "ru" to listOf("--", "Хороший", "Средний", "Умеренный", "Плохой", "Очень плохой"),
        "es" to listOf("--", "Bueno", "Regular", "Moderado", "Malo", "Muy malo"),
        "pt" to listOf("--", "Bom", "Regular", "Moderado", "Ruim", "Muito ruim"),
        "hi" to listOf("--", "अच्छा", "ठीक", "मध्यम", "खराब", "बहुत खराब"),
        "id" to listOf("--", "Baik", "Cukup", "Sedang", "Buruk", "Sangat Buruk"),
        "de" to listOf("--", "Gut", "Befriedigend", "Mäßig", "Schlecht", "Sehr schlecht"),
    )
    fun aqi(idx: Int): String = (AQI[lang] ?: AQI["en"]!!)[idx.coerceIn(0, 5)]

    // Snow-depth body levels, shallow to deep.
    private val LEVELS = mapOf(
        "en" to listOf("ANKLE", "KNEE", "THIGH", "HIPS", "WAIST", "CHEST", "NECK"),
        "ru" to listOf("ЩИКОЛОТКА", "КОЛЕНО", "БЕДРО", "БЁДРА", "ПОЯС", "ГРУДЬ", "ШЕЯ"),
        "es" to listOf("TOBILLO", "RODILLA", "MUSLO", "CADERA", "CINTURA", "PECHO", "CUELLO"),
        "pt" to listOf("TORNOZELO", "JOELHO", "COXA", "QUADRIL", "CINTURA", "PEITO", "PESCOÇO"),
        "hi" to listOf("टखना", "घुटना", "जांघ", "कूल्हे", "कमर", "छाती", "गर्दन"),
        "id" to listOf("MATA KAKI", "LUTUT", "PAHA", "PINGGUL", "PINGGANG", "DADA", "LEHER"),
        "de" to listOf("KNÖCHEL", "KNIE", "SCHENKEL", "HÜFTE", "TAILLE", "BRUST", "HALS"),
    )
    fun level(idx: Int): String = (LEVELS[lang] ?: LEVELS["en"]!!)[idx.coerceIn(0, 6)]
}
