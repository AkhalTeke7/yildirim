import java.net.*;
public class T {
    public static void main(String[] a) throws Exception {
        for (String u : a) {
            long t = System.currentTimeMillis();
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
                c.setConnectTimeout(15000);
                c.setReadTimeout(20000);
                c.setRequestProperty("User-Agent", "Mozilla/5.0");
                System.out.println(u + " -> " + c.getResponseCode() + " in " + (System.currentTimeMillis() - t) + "ms");
                c.disconnect();
            } catch (Exception e) {
                System.out.println(u + " -> " + e + " in " + (System.currentTimeMillis() - t) + "ms");
            }
        }
    }
}
