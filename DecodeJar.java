import java.io.*;

/**
 * DecodeJar — restore JAR from base64 text file.
 * Works on JDK 6/7/8+ (uses reflection for Base64 to avoid compile errors).
 *
 * Usage in Eclipse:
 *   Program arguments: javaparser-core-3.25.10.b64.txt javaparser-core-3.25.10.jar
 */
public class DecodeJar {
    public static void main(String[] args) throws Exception {
        if (args.length < 2) {
            System.out.println("Usage: DecodeJar <input.b64.txt> <output.jar>");
            return;
        }
        StringBuilder sb = new StringBuilder();
        BufferedReader r = new BufferedReader(new FileReader(args[0]));
        String line;
        while ((line = r.readLine()) != null) sb.append(line.trim());
        r.close();

        byte[] bytes = decode(sb.toString());
        FileOutputStream fos = new FileOutputStream(args[1]);
        fos.write(bytes);
        fos.close();
        System.out.println("Decoded " + bytes.length + " bytes -> " + args[1]);
    }

    static byte[] decode(String s) throws Exception {
        // Try JDK 8+ java.util.Base64 first
        try {
            Class<?> c = Class.forName("java.util.Base64");
            Object dec = c.getMethod("getDecoder").invoke(null);
            return (byte[]) dec.getClass().getMethod("decode", String.class).invoke(dec, s);
        } catch (ClassNotFoundException e) {
            // fall through to JDK 6/7 fallback
        }
        // JDK 6/7 fallback: sun.misc.BASE64Decoder
        try {
            Class<?> c = Class.forName("sun.misc.BASE64Decoder");
            Object dec = c.newInstance();
            return (byte[]) c.getMethod("decodeBuffer", String.class).invoke(dec, s);
        } catch (Exception e) {
            // last resort: manual decode
        }
        return manualDecode(s);
    }

    static byte[] manualDecode(String s) {
        String cleaned = s.replaceAll("[^A-Za-z0-9+/=]", "");
        int pad = 0;
        if (cleaned.endsWith("==")) pad = 2;
        else if (cleaned.endsWith("=")) pad = 1;
        int len = cleaned.length() * 3 / 4 - pad;
        byte[] out = new byte[len];
        int[] map = new int[128];
        String alpha = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
        for (int i = 0; i < alpha.length(); i++) map[alpha.charAt(i)] = i;
        int oi = 0;
        for (int i = 0; i < cleaned.length(); i += 4) {
            int b0 = map[cleaned.charAt(i)];
            int b1 = map[cleaned.charAt(i + 1)];
            int b2 = cleaned.charAt(i + 2) == '=' ? 0 : map[cleaned.charAt(i + 2)];
            int b3 = cleaned.charAt(i + 3) == '=' ? 0 : map[cleaned.charAt(i + 3)];
            if (oi < len) out[oi++] = (byte) ((b0 << 2) | (b1 >> 4));
            if (oi < len) out[oi++] = (byte) ((b1 << 4) | (b2 >> 2));
            if (oi < len) out[oi++] = (byte) ((b2 << 6) | b3);
        }
        return out;
    }
}
