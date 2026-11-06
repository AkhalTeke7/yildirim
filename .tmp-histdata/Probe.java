import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.time.format.*;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;

/** Faithful port of the app's HistDataProtocol + HistDataDownload network path. */
public class Probe {
    static final String ORIGIN = "https://www.histdata.com";
    static final String UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36";

    static final Pattern ATTRIBUTE = Pattern.compile("([a-zA-Z][a-zA-Z0-9_-]*)\\s*=\\s*(['\"])(.*?)\\2", Pattern.DOTALL);
    static final Pattern INPUTS = Pattern.compile("<input\\b[^>]*>", Pattern.CASE_INSENSITIVE);
    static final Pattern FORMS = Pattern.compile("<form\\b([^>]*)>(.*?)</form\\s*>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    static final Pattern CSV_NAME = Pattern.compile("DAT_(?:ASCII|NT)_([A-Z]{6})_M1_(\\d{4}(?:\\d{2})?)\\.csv", Pattern.CASE_INSENSITIVE);
    static final Pattern CATALOG_ROW = Pattern.compile(
        "<a\\b[^>]*href=[\"'](/download-free-forex-historical-data/\\?/ascii/1-minute-bar-quotes/([A-Za-z0-9]+))[\"'][^>]*>.*?</a\\s*>\\s*<br\\s*/?>\\s*\\(([^)]+)\\)",
        Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    static HttpURLConnection connection(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(30000);
        c.setReadTimeout(120000);
        c.setRequestProperty("User-Agent", UA);
        return c;
    }

    static String page(String url) throws Exception {
        HttpURLConnection c = connection(url);
        try {
            int status = c.getResponseCode();
            if (status != 200) throw new IOException("HTTP " + status + " for " + url + " (" + c.getHeaderField("Location") + ")");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                byte[] b = new byte[8192]; int n;
                while ((n = in.read(b)) >= 0) out.write(b, 0, n);
            }
            return out.toString(StandardCharsets.UTF_8);
        } finally { c.disconnect(); }
    }

    static Map<String, String> attributes(String tag) {
        Map<String, String> m = new LinkedHashMap<>();
        Matcher a = ATTRIBUTE.matcher(tag);
        while (a.find()) m.put(a.group(1).toLowerCase(Locale.US), a.group(3).replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'"));
        return m;
    }

    static LocalDate today = LocalDate.now(ZoneOffset.UTC);

    static List<String> plannedPeriods(YearMonth start) {
        YearMonth from = start.isBefore(YearMonth.of(2000, 1)) ? YearMonth.of(2000, 1) : start;
        YearMonth last = YearMonth.from(today);
        if (from.isAfter(last)) throw new IllegalArgumentException("No HistData periods available yet");
        List<String> periods = new ArrayList<>();
        for (int y = from.getYear(); y < last.getYear(); y++) periods.add(Integer.toString(y));
        int firstMonth = from.getYear() == last.getYear() ? from.getMonthValue() : 1;
        for (int m = firstMonth; m <= last.getMonthValue(); m++) periods.add(String.format(Locale.US, "%04d%02d", last.getYear(), m));
        return periods;
    }

    static YearMonth catalogStart(String html, String symbol) {
        Matcher row = CATALOG_ROW.matcher(html);
        List<String[]> matches = new ArrayList<>();
        while (row.find()) if (row.group(2).equalsIgnoreCase(symbol)) matches.add(new String[]{row.group(2), row.group(3)});
        System.out.println("  catalog rows for " + symbol + ": " + matches.size() + (matches.isEmpty() ? "" : " -> " + matches.get(0)[1]));
        if (matches.size() != 1) throw new IllegalArgumentException("HistData catalog has no unique start date for " + symbol);
        DateTimeFormatter f = new DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern("uuuu/MMMM").toFormatter(Locale.US);
        return YearMonth.parse(matches.get(0)[1].trim(), f);
    }

    static List<String> periods(String html, String symbol) {
        Pattern link = Pattern.compile("/download-free-forex-historical-data/\\?/ascii/1-minute-bar-quotes/" + symbol.toLowerCase(Locale.US) + "/(\\d{4})(?:/(\\d{1,2}))?(?=[\"'?#])", Pattern.CASE_INSENSITIVE);
        Matcher m = link.matcher(html);
        TreeSet<String> out = new TreeSet<>();
        while (m.find()) {
            int year = Integer.parseInt(m.group(1));
            String month = m.group(2);
            if (!(year >= 1900 && year <= 2100)) throw new IllegalArgumentException("bad year");
            out.add(month == null ? Integer.toString(year) : String.format(Locale.US, "%04d%02d", year, Integer.parseInt(month)));
        }
        return new ArrayList<>(out);
    }

    /** Returns the six form fields, exactly as HistDataProtocol.downloadFields does. */
    static LinkedHashMap<String, String> downloadFields(String html, String symbol, String period) throws Exception {
        Matcher fm = FORMS.matcher(html);
        String body = null;
        int hits = 0;
        while (fm.find()) {
            if ("file_down".equals(attributes(fm.group(1)).get("id"))) { hits++; body = fm.group(2); }
        }
        System.out.println("  <form id=\"file_down\"> occurrences: " + hits);
        if (hits != 1 || body == null) throw new IOException("HistData download form missing or ambiguous for " + period);
        List<String[]> fields = new ArrayList<>();
        Matcher im = INPUTS.matcher(body);
        while (im.find()) {
            Map<String, String> a = attributes(im.group());
            if (a.containsKey("name")) fields.add(new String[]{a.get("name"), a.getOrDefault("value", "")});
        }
        List<String> required = List.of("tk", "date", "datemonth", "platform", "timeframe", "fxpair");
        for (String name : required) {
            long count = fields.stream().filter(x -> x[0].equals(name)).count();
            if (count != 1) throw new IOException("Invalid download form: " + name + " appears " + count + " times");
        }
        LinkedHashMap<String, String> selected = new LinkedHashMap<>();
        for (String[] f : fields) if (required.contains(f[0])) selected.put(f[0], f[1]);
        System.out.println("  form fields: " + selected);
        if (selected.get("tk").isBlank() || selected.get("tk").length() > 256) throw new IOException("bad tk");
        if (!selected.get("date").equals(period.substring(0, 4))) throw new IOException("date mismatch: form=" + selected.get("date") + " period=" + period);
        if (!selected.get("datemonth").equals(period)) throw new IOException("datemonth mismatch: form=" + selected.get("datemonth") + " period=" + period);
        if (!"ASCII".equalsIgnoreCase(selected.get("platform"))) throw new IOException("unexpected platform " + selected.get("platform"));
        if (!"M1".equalsIgnoreCase(selected.get("timeframe"))) throw new IOException("unexpected timeframe " + selected.get("timeframe"));
        if (!symbol.equalsIgnoreCase(selected.get("fxpair"))) throw new IOException("unexpected fxpair " + selected.get("fxpair"));
        return selected;
    }

    static void download(String symbol, String period, Path destination, boolean followRedirects) throws Exception {
        String suffix = period.length() == 4 ? period : period.substring(0, 4) + "/" + Integer.parseInt(period.substring(4));
        String url = ORIGIN + "/download-free-forex-historical-data/?/ascii/1-minute-bar-quotes/" + symbol.toLowerCase(Locale.US) + "/" + suffix;
        System.out.println("  period page " + url);
        String html = page(url);
        System.out.println("  page bytes " + html.length());
        LinkedHashMap<String, String> fields = downloadFields(html, symbol, period);
        StringBuilder body = new StringBuilder();
        for (Map.Entry<String, String> e : fields.entrySet()) {
            if (body.length() > 0) body.append('&');
            body.append(URLEncoder.encode(e.getKey(), "UTF-8")).append('=').append(URLEncoder.encode(e.getValue(), "UTF-8"));
        }
        byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
        HttpURLConnection c = connection(ORIGIN + "/get.php");
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Referer", url);
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        c.setFixedLengthStreamingMode(bytes.length);
        try (OutputStream o = c.getOutputStream()) { o.write(bytes); }
        int status = c.getResponseCode();
        System.out.println("  POST /get.php -> " + status + " content-type=" + c.getHeaderField("Content-Type") + " disposition=" + c.getHeaderField("Content-Disposition"));
        if (status != 200) {
            InputStream err = c.getErrorStream();
            if (err != null) System.out.println("  error body: " + new String(err.readAllBytes(), StandardCharsets.UTF_8).substring(0, Math.min(400, 0)) );
            throw new IOException("HTTP " + status);
        }
        try (InputStream in = c.getInputStream(); OutputStream out = new BufferedOutputStream(Files.newOutputStream(destination))) {
            byte[] b = new byte[16384]; long total = 0; int n;
            while ((n = in.read(b)) >= 0) { total += n; out.write(b, 0, n); }
            System.out.println("  archive bytes " + total);
            if (total == 0) throw new IOException("empty archive");
        } finally { c.disconnect(); }
    }

    /** Port of readArchive: returns row count or throws. */
    static int readArchive(Path file, String symbol, String period) throws Exception {
        int count = 0; boolean found = false; long previous = Long.MIN_VALUE;
        try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(file), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                System.out.println("  zip entry: " + entry.getName());
                String name = entry.getName().substring(entry.getName().lastIndexOf('/') + 1);
                Matcher m = CSV_NAME.matcher(name);
                if (m.matches()) {
                    if (found || !m.group(1).equalsIgnoreCase(symbol) || !m.group(2).equals(period)) throw new IOException("Archive symbol or period mismatch: " + name + " vs " + symbol + "/" + period);
                    found = true;
                    BufferedReader r = new BufferedReader(new InputStreamReader(zip, StandardCharsets.UTF_8));
                    String line;
                    while ((line = r.readLine()) != null) {
                        count++;
                        String clean = line.startsWith("\uFEFF") ? line.substring(1) : line;
                        String[] parts = clean.split(";", -1);
                        if (parts.length != 6) throw new IOException("row " + count + " has " + parts.length + " fields: " + clean);
                        if (!parts[0].startsWith(period)) throw new IOException("row " + count + " starts with " + parts[0] + " but period is " + period);
                        LocalDateTime local = LocalDateTime.parse(parts[0], DateTimeFormatter.ofPattern("uuuuMMdd HHmmss", Locale.US).withResolverStyle(ResolverStyle.STRICT));
                        long time = local.toInstant(ZoneOffset.ofHours(-5)).toEpochMilli();
                        if (time <= previous) throw new IOException("row " + count + " not increasing");
                        previous = time;
                        double[] v = new double[5];
                        for (int i = 0; i < 5; i++) v[i] = Double.parseDouble(parts[i + 1]);
                        if (!(v[2] > 0 && v[2] <= Math.min(v[0], v[3]) && v[1] >= Math.max(v[0], v[3]) && v[4] >= 0)) throw new IOException("row " + count + " invalid OHLC: " + clean);
                    }
                } else if (name.toLowerCase().endsWith(".csv")) {
                    throw new IOException("Unexpected CSV in HistData archive: " + name);
                }
                zip.closeEntry();
            }
        }
        if (!found || count == 0) throw new IOException("No M1 candles in archive");
        return count;
    }

    public static void main(String[] args) throws Exception {
        System.out.println("today(UTC) = " + today);
        System.out.println("[1] catalog");
        String catalog = page(ORIGIN + "/download-free-forex-data/?/ascii/1-minute-bar-quotes");
        System.out.println("  catalog bytes " + catalog.length());
        YearMonth start = catalogStart(catalog, "EURUSD");
        System.out.println("  start = " + start);
        List<String> planned = plannedPeriods(start);
        System.out.println("  planned periods = " + planned.size() + " first=" + planned.get(0) + " last=" + planned.get(planned.size() - 1));
        List<String> listed = periods(page(ORIGIN + "/download-free-forex-historical-data/?/ascii/1-minute-bar-quotes/eurusd"), "EURUSD");
        System.out.println("  listed on index page = " + listed.size() + " " + listed);
        List<String> missing = new ArrayList<>(planned);
        missing.removeAll(listed);
        System.out.println("  planned-but-not-listed = " + missing);

        for (String period : new String[]{"2026", "202610", "2025", "2000"}) {
            System.out.println("[2] download " + period);
            Path zip = Paths.get(".tmp-histdata/probe-" + period + ".zip");
            try {
                download("EURUSD", period, zip, false);
                System.out.println("  rows = " + readArchive(zip, "EURUSD", period));
            } catch (Exception e) {
                System.out.println("  FAILED: " + e.getClass().getSimpleName() + ": " + e.getMessage());
            }
        }
    }
}
