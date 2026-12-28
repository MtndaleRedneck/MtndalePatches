package app.mtndalepatches.extension.swiftkey.tidy;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URL;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Properties;

/**
 * Sign in with Cloudflare, so nobody has to copy a key. The user approves in their browser, which comes back to a
 * one-time listener on this phone (OAuth with PKCE, so no secret is built into the app).
 */
public final class Connect {
    private Connect() {}

    private static final String CLIENT = "44e679fa41ffd51690bc4ed8d7b852f8";
    private static final int PORT = 8976;
    private static final String PATH = "/tidyup";
    private static final String REDIRECT = "http://127.0.0.1:" + PORT + PATH;
    private static final String SCOPES = "ai.read account-settings.read offline_access";
    /** Long enough to sign up and confirm an email address on the way. */
    private static final long WAIT_MS = 30 * 60 * 1000;

    /** Told once, on the listener's thread: null when an account is waiting to be confirmed, otherwise the problem. */
    public interface Done {
        void done(String problem);
    }

    /** A finished sign-in that waits, in memory only, for the user to say which account to use. */
    public static final class Pending {
        public final String[] names;
        private final String[] ids;
        private final JSONObject tokens;
        private final long until = System.currentTimeMillis() + WAIT_MS;

        private Pending(String[] names, String[] ids, JSONObject tokens) {
            this.names = names;
            this.ids = ids;
            this.tokens = tokens;
        }
    }

    private static ServerSocket listening;
    private static long until;
    private static Pending pending;
    /** Goes up on every new try and every cancel, so a late answer is thrown away. */
    private static int attempt;

    private static Socket accepted;

    public static synchronized Pending pending(Context context) {
        if (pending != null && System.currentTimeMillis() > pending.until) cancel(context);
        return pending;
    }

    /** Saves the sign-in for the account the user picked. */
    public static boolean confirm(Context context, Pending chosen, int which) {
        synchronized (Cloudflare.class) {
            synchronized (Connect.class) {
                if (pending != chosen || which < 0 || which >= chosen.ids.length) return false;
                // The list may have been left open past its time.
                if (System.currentTimeMillis() > chosen.until) {
                    cancel(context);
                    return false;
                }
                pending = null;
            }
            boolean saved = Cloudflare.signedIn(context, chosen.ids[which], chosen.tokens);
            if (!saved) revoke(context, chosen.tokens.optString("refresh_token"));
            return saved;
        }
    }

    private static synchronized boolean current(int mine) {
        return mine == attempt;
    }

    private static synchronized boolean offer(int mine, Pending found) {
        if (mine != attempt) return false;
        pending = found;
        return true;
    }

    /** Starts listening and returns the page to open, or null if this phone would not let us listen. */
    public static synchronized String start(Context context, Done done) {
        cancel(context);
        try {
            ServerSocket server = bind();
            listening = server;
            until = System.currentTimeMillis() + WAIT_MS;
            String verifier = random(48);
            String state = random(16);
            String challenge = encode(MessageDigest.getInstance("SHA-256")
                    .digest(verifier.getBytes(StandardCharsets.US_ASCII)));
            int mine = attempt;
            Context app = context.getApplicationContext();
            long end = until;
            save(app, verifier, state, end);
            new Thread(() -> listen(app, mine, server, verifier, state, end, done), "mtndale-tidy-connect").start();
            ConnectService.hold(app);
            return "https://dash.cloudflare.com/oauth2/auth?response_type=code&client_id=" + CLIENT
                    + "&redirect_uri=" + form(REDIRECT) + "&scope=" + form(SCOPES).replace("+", "%20")
                    + "&state=" + state + "&code_challenge=" + challenge + "&code_challenge_method=S256";
        } catch (IOException | NoSuchAlgorithmException failure) {
            cancel(context);
            return null;
        }
    }

    /** A sign-in that is still waiting for the browser or for the account to be picked. */
    static synchronized boolean waiting() {
        long now = System.currentTimeMillis();
        return (pending != null && now <= pending.until)
                || (listening != null && !listening.isClosed() && now <= until);
    }

    /**
     * Listens again for a sign-in begun before this app's process was closed, so the browser can still come back.
     * False when there is none.
     */
    public static synchronized boolean resume(Context context, Done done) {
        if (waiting()) return true;
        Context app = context.getApplicationContext();
        Properties kept = load(app);
        if (kept == null) return false;
        try {
            long end = Long.parseLong(kept.getProperty("until", "0"));
            String verifier = kept.getProperty("verifier"), state = kept.getProperty("state");
            if (verifier == null || state == null || System.currentTimeMillis() >= end) {
                forgetWaiting(app);
                return false;
            }
            ServerSocket server = bind();
            listening = server;
            until = end;
            int mine = attempt;
            new Thread(() -> listen(app, mine, server, verifier, state, end, done), "mtndale-tidy-connect").start();
            return true;
        } catch (IOException | NumberFormatException failure) {
            return false;
        }
    }

    private static ServerSocket bind() throws IOException {
        ServerSocket server = new ServerSocket();
        try {
            server.setReuseAddress(true);
            server.bind(new InetSocketAddress(InetAddress.getByAddress(new byte[]{127, 0, 0, 1}), PORT));
            return server;
        } catch (IOException failure) {
            close(server);
            throw failure;
        }
    }

    // App-private and outside backup. Without the browser's code these two values are good for nothing.
    private static File waitingFile(Context context) {
        return new File(context.getNoBackupFilesDir(), "mtndale_tidy_signin");
    }

    private static void save(Context context, String verifier, String state, long end) {
        Properties values = new Properties();
        values.setProperty("verifier", verifier);
        values.setProperty("state", state);
        values.setProperty("until", Long.toString(end));
        try (OutputStream out = new FileOutputStream(waitingFile(context))) {
            values.store(out, null);
        } catch (IOException full) {
            // Still listening; it just can't be resumed.
        }
    }

    private static Properties load(Context context) {
        try (InputStream in = new FileInputStream(waitingFile(context))) {
            Properties values = new Properties();
            values.load(in);
            return values;
        } catch (IOException | IllegalArgumentException none) {
            return null;
        }
    }

    private static void forgetWaiting(Context context) {
        waitingFile(context).delete();
    }

    public static synchronized void cancel(Context context) {
        attempt++;
        forgetWaiting(context.getApplicationContext());
        if (pending != null) {
            revoke(context, pending.tokens.optString("refresh_token"));
            pending = null;
        }
        close(accepted);
        accepted = null;
        close(listening);
        listening = null;
    }

    private static void close(java.io.Closeable open) {
        if (open == null) return;
        try {
            open.close();
        } catch (IOException ignored) {
            // Already closed.
        }
    }

    private static synchronized boolean accept(int mine, Socket browser) {
        if (mine != attempt) return false;
        accepted = browser;
        return true;
    }

    private static synchronized void answered(Context context, int mine) {
        if (mine == attempt) forgetWaiting(context);
    }

    private static void listen(Context context, int mine, ServerSocket server, String verifier, String state, long end,
            Done done) {
        try {
            while (System.currentTimeMillis() < end) {
                server.setSoTimeout((int) Math.max(1, end - System.currentTimeMillis()));
                try (Socket browser = server.accept()) {
                    if (!accept(mine, browser)) return;
                    browser.setSoTimeout(5000);
                    String line = requestLine(browser.getInputStream(), Math.min(end, System.currentTimeMillis() + 5000));
                    // Only the answer to this sign-in counts; anything else on the port is turned away.
                    String query = query(line);
                    if (query == null || !once(query) || !state.equals(value(query, "state"))) {
                        answer(browser, "404 Not Found", "Nothing here.");
                        continue;
                    }
                    // The code works once, so there is nothing to resume from here on.
                    answered(context, mine);
                    String problem = finish(context, mine, value(query, "code"), verifier);
                    answer(browser, "200 OK", problem == null
                            ? "Almost done. Go back to your keyboard settings to confirm the account."
                            : problem + " Go back to your keyboard settings and try again.");
                    if (current(mine)) done.done(problem);
                    return;
                } catch (IOException dropped) {
                    // A browser may open a spare connection and send nothing. Keep waiting.
                    if (server.isClosed()) return;
                }
            }
        } catch (IOException closed) {
            // Cancelled.
        } finally {
            try {
                server.close();
            } catch (IOException ignored) {
                // Already closed.
            }
        }
    }

    /**
     * The first line of the request, with the rest of its headers read and dropped so the answer is not lost. Null
     * when it is too long or too slow.
     */
    private static String requestLine(InputStream in, long until) throws IOException {
        StringBuilder all = new StringBuilder();
        while (all.length() < 16_384 && System.currentTimeMillis() < until) {
            int next = in.read();
            if (next < 0) break;
            all.append((char) next);
            if (next == '\n' && (all.toString().endsWith("\n\r\n") || all.toString().endsWith("\n\n"))) {
                return all.substring(0, all.indexOf("\n")).trim();
            }
        }
        return null;
    }

    /** No answer names its code or state twice. */
    private static boolean once(String query) {
        int codes = 0, states = 0;
        for (String part : query.split("&")) {
            if (part.startsWith("code=")) codes++;
            if (part.startsWith("state=")) states++;
        }
        return codes <= 1 && states == 1;
    }

    private static String query(String line) {
        if (line == null) return null;
        String start = "GET " + PATH + "?";
        int end = line.lastIndexOf(' ');
        return line.startsWith(start) && end > start.length() ? line.substring(start.length(), end) : null;
    }

    private static String value(String query, String name) {
        for (String part : query.split("&")) {
            if (part.startsWith(name + "=")) {
                try {
                    return URLDecoder.decode(part.substring(name.length() + 1), "UTF-8");
                } catch (IOException | IllegalArgumentException bad) {
                    return null;
                }
            }
        }
        return null;
    }

    private static void answer(Socket browser, String status, String words) throws IOException {
        byte[] page = ("<!doctype html><meta charset=utf-8><meta name=viewport content='width=device-width'>"
                + "<title>Tidy up</title><body style='font:20px sans-serif;margin:2em'><p>" + words + "</p>")
                .getBytes(StandardCharsets.UTF_8);
        OutputStream out = browser.getOutputStream();
        out.write(("HTTP/1.1 " + status + "\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: "
                + page.length + "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n")
                .getBytes(StandardCharsets.US_ASCII));
        out.write(page);
        out.flush();
    }

    /** Trades the code for tokens and finds the accounts they are for. */
    private static String finish(Context context, int mine, String code, String verifier) {
        if (code == null) return "Cloudflare was not connected.";
        String refresh = null;
        boolean kept = false;
        try {
            JSONObject tokens = token("grant_type=authorization_code&code=" + form(code)
                    + "&redirect_uri=" + form(REDIRECT) + "&code_verifier=" + form(verifier));
            if (tokens == null || !tokens.has("refresh_token")) return "Cloudflare did not finish signing you in.";
            refresh = tokens.getString("refresh_token");
            HttpURLConnection connection = open("https://api.cloudflare.com/client/v4/accounts");
            connection.setRequestProperty("Authorization", "Bearer " + tokens.getString("access_token"));
            try {
                if (connection.getResponseCode() != 200) return "Cloudflare did not share your account.";
                JSONArray accounts = new JSONObject(read(connection.getInputStream())).getJSONArray("result");
                if (accounts.length() == 0) return "Cloudflare did not share your account.";
                String[] names = new String[accounts.length()], ids = new String[accounts.length()];
                for (int i = 0; i < ids.length; i++) {
                    ids[i] = accounts.getJSONObject(i).getString("id");
                    names[i] = accounts.getJSONObject(i).optString("name", ids[i]);
                }
                kept = offer(mine, new Pending(names, ids, tokens));
                return kept ? null : "Cancelled.";
            } finally {
                connection.disconnect();
            }
        } catch (Exception failure) {
            return "Couldn't reach Cloudflare.";
        } finally {
            if (!kept && refresh != null) revoke(context, refresh);
        }
    }

    /** New tokens, or null when Cloudflare says this sign-in no longer works. Throws when it can't be asked. */
    static JSONObject token(String form) throws Exception {
        HttpURLConnection connection = post("https://dash.cloudflare.com/oauth2/token", form);
        try {
            int status = connection.getResponseCode();
            if (status == 400 || status == 401) return null;
            if (status != 200) throw new IOException("token " + status);
            return new JSONObject(read(connection.getInputStream()));
        } finally {
            connection.disconnect();
        }
    }

    static String refreshForm(String refresh) throws IOException {
        return "grant_type=refresh_token&refresh_token=" + form(refresh);
    }

    /** Ends the sign-in at Cloudflare too, and says so if that could not be done. The phone forgets it either way. */
    static void revoke(Context context, String refresh) {
        Context app = context.getApplicationContext();
        Runnable end = () -> {
            boolean reached = false;
            try {
                HttpURLConnection connection = post("https://dash.cloudflare.com/oauth2/revoke",
                        "token=" + form(refresh));
                reached = connection.getResponseCode() == 200;
                connection.disconnect();
            } catch (IOException offline) {
                // Reported below.
            }
            if (!reached) new Handler(Looper.getMainLooper()).post(() -> Toast.makeText(app, "Removed from this phone, "
                    + "but Cloudflare couldn't be told. You can remove Tidy up from your Cloudflare account.",
                    Toast.LENGTH_LONG).show());
        };
        Work.end(end);
    }

    private static HttpURLConnection open(String address) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        connection.setConnectTimeout(8000);
        connection.setReadTimeout(20000);
        connection.setInstanceFollowRedirects(false);
        return connection;
    }

    private static HttpURLConnection post(String address, String form) throws IOException {
        HttpURLConnection connection = open(address);
        connection.setDoOutput(true);
        connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        try (OutputStream out = connection.getOutputStream()) {
            out.write((form + "&client_id=" + CLIENT).getBytes(StandardCharsets.US_ASCII));
        }
        return connection;
    }

    private static String read(InputStream stream) throws IOException {
        try (InputStream in = stream) {
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            for (int n; (n = in.read(buffer)) > 0 && bytes.size() < 1_000_000; ) bytes.write(buffer, 0, n);
            return bytes.toString("UTF-8");
        }
    }

    private static String form(String value) throws IOException {
        return URLEncoder.encode(value, "UTF-8");
    }

    private static String random(int length) {
        byte[] bytes = new byte[length];
        new SecureRandom().nextBytes(bytes);
        return encode(bytes);
    }

    private static String encode(byte[] bytes) {
        return Base64.encodeToString(bytes, Base64.URL_SAFE | Base64.NO_PADDING | Base64.NO_WRAP);
    }
}
