package com.home.tvlauncher;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Plain-JVM checks of the launcher's pure logic (no Android device, no test library).
 * Run by tests/run-tests.ps1 after build.ps1. Exits 1 if any check fails.
 */
public final class LogicTest {
    private static int run, failed;

    static byte[] ip(String literal) {
        try { return java.net.InetAddress.getByName(literal).getAddress(); } catch (Exception e) { return null; }
    }

    /** A phone that connects and sends nothing: the Deadline (with its socket) must time out, not wait. */
    static String silentSocket() {
        try (java.net.ServerSocket s = new java.net.ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress());
             java.net.Socket phone = new java.net.Socket(java.net.InetAddress.getLoopbackAddress(), s.getLocalPort());
             java.net.Socket tv = s.accept()) {
            Thread giveUp = new Thread(() -> { // so a broken Deadline fails the check instead of hanging it
                try { Thread.sleep(3000); phone.close(); } catch (Exception ignored) { }
            });
            giveUp.setDaemon(true);
            giveUp.start();
            long t0 = System.currentTimeMillis();
            try {
                int got = new NotesLink.Deadline(tv.getInputStream(), t0 + 300, tv).read();
                return "read " + got + " after " + (System.currentTimeMillis() - t0) + " ms";
            } catch (java.net.SocketTimeoutException late) {
                long took = System.currentTimeMillis() - t0;
                return took < 2000 ? "timed out" : "timed out late (" + took + " ms)";
            }
        } catch (Exception e) {
            return e.toString();
        }
    }

    /** A phone that connects and sends nothing: how the head read ends, and roughly when. */
    static String silentHead() {
        try (java.net.ServerSocket s = new java.net.ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress());
             java.net.Socket phone = new java.net.Socket(java.net.InetAddress.getLoopbackAddress(), s.getLocalPort());
             java.net.Socket tv = s.accept()) {
            Thread giveUp = new Thread(() -> { // a head deadline that is too long fails the check instead of hanging it
                try { Thread.sleep(4000); phone.close(); } catch (Exception ignored) { }
            });
            giveUp.setDaemon(true);
            giveUp.start();
            long t0 = System.currentTimeMillis();
            try {
                String head = NotesLink.readHeadBy(tv.getInputStream(), t0 + NotesLink.HEAD_MS, tv);
                return "no timeout (" + head + ") after " + (System.currentTimeMillis() - t0) + " ms";
            } catch (java.net.SocketTimeoutException late) {
                long took = System.currentTimeMillis() - t0;
                return took >= 1500 && took <= 4500 ? "let go after about 2 s" : "let go after " + took + " ms";
            }
        } catch (Exception e) {
            return e.toString();
        }
    }

    /**
     * A connection that waited in the queue until after its time was up (accepted 2.5 s ago): a phone that had sent
     * its request is still read; a silent one is let go straight away, without waiting.
     */
    static String queuedHead(boolean sent) {
        try (java.net.ServerSocket s = new java.net.ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress());
             java.net.Socket phone = new java.net.Socket(java.net.InetAddress.getLoopbackAddress(), s.getLocalPort());
             java.net.Socket tv = s.accept()) {
            if (sent) {
                phone.getOutputStream().write("GET /api/notes HTTP/1.1\r\nHost: x\r\n\r\n".getBytes(java.nio.charset.StandardCharsets.ISO_8859_1));
                phone.getOutputStream().flush();
                Thread.sleep(200); // it has arrived at the TV
            }
            Thread giveUp = new Thread(() -> { // a reader that waits anyway fails the check instead of hanging it
                try { Thread.sleep(4000); phone.close(); } catch (Exception ignored) { }
            });
            giveUp.setDaemon(true);
            giveUp.start();
            tv.setSoTimeout(5000);
            long acceptedAt = System.currentTimeMillis() - 2500, t0 = System.currentTimeMillis();
            try {
                String head = NotesLink.readHeadBy(tv.getInputStream(), acceptedAt + NotesLink.HEAD_MS, tv);
                return head == null ? "closed after " + (System.currentTimeMillis() - t0) + " ms" : "read: " + head.split("\r\n")[0];
            } catch (java.net.SocketTimeoutException late) {
                long took = System.currentTimeMillis() - t0;
                return took < 1200 ? "let go at once" : "let go after " + took + " ms";
            }
        } catch (Exception e) {
            return e.toString();
        }
    }

    /**
     * Runs {@link NotesLink#handle} on a loopback socket (1.2.8). {@code head}: what the phone sends first (null: nothing);
     * {@code body}: sent 300 ms later, after the opening is closed when {@code closeBeforeBody}. Returns how handle
     * ended, how long it took, and whether the phone got any answer.
     */
    static String linkHandle(String head, boolean openAtStart, boolean closeBeforeBody, String body, long acceptedAgo) {
        try (java.net.ServerSocket s = new java.net.ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress());
             java.net.Socket phone = new java.net.Socket(java.net.InetAddress.getLoopbackAddress(), s.getLocalPort());
             java.net.Socket tv = s.accept()) {
            final NotesLink.Opening op = new NotesLink.Opening("123456", "tv:8790");
            op.open = openAtStart;
            if (head != null) { phone.getOutputStream().write(head.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1)); phone.getOutputStream().flush(); }
            Thread later = new Thread(() -> {
                try {
                    Thread.sleep(300);
                    if (closeBeforeBody) op.open = false;
                    if (body != null) { phone.getOutputStream().write(body.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1)); phone.getOutputStream().flush(); }
                    Thread.sleep(5000); phone.close(); // a handler that waits anyway fails the check instead of hanging it
                } catch (Exception ignored) { }
            });
            later.setDaemon(true);
            later.start();
            tv.setSoTimeout(6000);
            long t0 = System.currentTimeMillis();
            String how;
            try { new NotesLink().handle(tv, op, System.currentTimeMillis() - acceptedAgo); how = "returned"; }
            catch (java.net.SocketTimeoutException e) { how = "let go"; }
            catch (Throwable e) { how = "threw"; }
            long took = System.currentTimeMillis() - t0;
            tv.shutdownOutput();
            phone.setSoTimeout(2000);
            int answer;
            try { answer = phone.getInputStream().read(); } catch (Exception e) { answer = -2; }
            return how + (took < 1200 ? " quickly" : " after " + took + " ms") + (answer < 0 ? ", no answer" : ", answered");
        } catch (Exception e) {
            return e.toString();
        }
    }

    /** A fake view with a listener count, for {@link WholeTiles#moveListener}. */
    static final class Fake { int listeners; }

    /** The head of a quick request, and what is left in the stream after it (the body must not be lost). */
    static String headThenBody() {
        try {
            java.io.InputStream raw = new java.io.ByteArrayInputStream(
                    "POST /api/notes HTTP/1.1\r\nHost: x\r\n\r\nBODY".getBytes(java.nio.charset.StandardCharsets.ISO_8859_1));
            String head = NotesLink.readHeadBy(raw, System.currentTimeMillis() + NotesLink.HEAD_MS, null);
            byte[] rest = new byte[16];
            int n = raw.read(rest);
            return head.split("\r\n")[0] + " | " + new String(rest, 0, Math.max(n, 0), java.nio.charset.StandardCharsets.ISO_8859_1);
        } catch (Exception e) {
            return e.toString();
        }
    }

    /** One byte read through a Deadline stream: the byte, or -2 when it refused for lack of time. */
    static int deadlineRead(long until) {
        try {
            return new NotesLink.Deadline(new java.io.ByteArrayInputStream(new byte[] { 7 }), until).read();
        } catch (java.net.SocketTimeoutException late) {
            return -2;
        } catch (java.io.IOException e) {
            return -3;
        }
    }

    static String nest(String open, String close, int n) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < n; i++) b.append(open);
        for (int i = 0; i < n; i++) b.append(close);
        return b.toString();
    }

    static void deepJson() {
        int max = 64;
        eq("the limit in use: 64 deep fine", false, NotesLink.tooDeep(nest("[", "]", 64)));
        eq("the limit in use: 65 deep refused", true, NotesLink.tooDeep(nest("[", "]", 65)));
        eq("ordinary body fine", false, NotesLink.tooDeep("{\"action\":\"add\",\"text\":\"milk\",\"tags\":[[1],{\"a\":[2]}]}", max));
        eq("64 deep fine", false, NotesLink.tooDeep(nest("[", "]", 64), max));
        eq("65 deep refused", true, NotesLink.tooDeep(nest("[", "]", 65), max));
        eq("deep objects refused", true, NotesLink.tooDeep(nest("{\"a\":", "}", 65), max));
        eq("unclosed deep refused", true, NotesLink.tooDeep(nest("[", "", 100), max));
        eq("brackets in a string ignored", false, NotesLink.tooDeep("{\"text\":\"" + nest("[", "", 100) + "\"}", max));
        eq("escaped quote keeps the string open", false,
                NotesLink.tooDeep("{\"text\":\"a\\\"" + nest("[", "", 100) + "\"}", max));
        eq("escaped backslash ends before the quote", true,
                NotesLink.tooDeep("{\"text\":\"a\\\\\"," + nest("[", "", 100) + "}", max));
        eq("closing brackets lower the depth", false, NotesLink.tooDeep(nest("[", "]", 40) + nest("[", "]", 40), max));
        eq("closing braces lower the depth", false, NotesLink.tooDeep(nest("{\"a\":", "}", 40) + nest("{\"a\":", "}", 40), max));
        eq("stray closers don't go below 0", true, NotesLink.tooDeep("]]]]" + nest("[", "]", 65), max));
        eq("no body", false, NotesLink.tooDeep(null, max));
        String deep = nest("[", "", 100);
        eq("single-quoted string can't hide brackets", true, NotesLink.tooDeep("{'a':'\"','b':" + deep + "}", max));
        eq("block comment refused", true, NotesLink.tooDeep("{/* \" */\"b\":" + deep + "}", max));
        eq("line comment refused", true, NotesLink.tooDeep("{\"a\":1 // \"\n}", max));
        eq("hash comment refused", true, NotesLink.tooDeep("{\"a\":1 # \"\n}", max));
        eq("semicolon refused", true, NotesLink.tooDeep("{\"a\":1;\"b\":2}", max));
        eq("single quotes alone refused", true, NotesLink.tooDeep("{'a':1}", max));
        eq("byte-order mark at the start fine", false, NotesLink.tooDeep("\uFEFF{\"a\":1}", max));
        eq("numbers, true, false, null fine", false,
                NotesLink.tooDeep("{\"n\":-1.5e+3,\"t\":true,\"f\":false,\"z\":null,\"l\":[1,2]}", max));
        eq("backup-style escapes fine", false,
                NotesLink.tooDeep("{\n  \"url\": \"https:\\/\\/x.example\\/a\",\n\t\"q\": \"it's \\\"ok\\\" # ; /* [\"\r\n}", max));
    }

    static void sessionRule() {
        java.util.List<Integer> five = java.util.Arrays.asList(11, 12, 13, 14, 15);
        eq("all old sessions abandoned", five, Updater.leftovers(five, -1));
        eq("the one in use kept", java.util.Arrays.asList(11, 12, 14, 15), Updater.leftovers(five, 13));
        eq("none to abandon", java.util.Collections.emptyList(), Updater.leftovers(java.util.Collections.emptyList(), -1));
        eq("no list", java.util.Collections.emptyList(), Updater.leftovers(null, -1));
        eq("bad ids skipped", java.util.Arrays.asList(4), Updater.leftovers(java.util.Arrays.asList(-1, null, 4), -1));
        eq("each once", java.util.Arrays.asList(4), Updater.leftovers(java.util.Arrays.asList(4, 4), -1));
        eq("negative id skipped", java.util.Arrays.asList(4), Updater.leftovers(java.util.Arrays.asList(-2, 4), 7));
        eq("session 0 counts", java.util.Arrays.asList(0), Updater.leftovers(java.util.Arrays.asList(0), -1));
        eq("answer for the current install counts", true, Updater.current(42, 42));
        eq("answer for an older install ignored", false, Updater.current(41, 42));
        eq("answer without a session id counts", true, Updater.current(-1, 42));
        eq("answer before any install ignored", false, Updater.current(7, -1));
        eq("session 0 can be current", true, Updater.current(0, 0));
    }

    static void stampRule() {
        eq("changed stamp rebuilds", true, HomeActivity.rebuildFor(true, true, "a", "a", "b"));
        eq("same stamp doesn't", false, HomeActivity.rebuildFor(true, true, "a", "a", "a"));
        eq("closed screen doesn't", false, HomeActivity.rebuildFor(false, true, "a", "a", "b"));
        eq("older check doesn't", false, HomeActivity.rebuildFor(true, false, "a", "a", "b"));
        eq("screen rebuilt meanwhile doesn't", false, HomeActivity.rebuildFor(true, true, "a", "c", "b"));
        eq("failed read doesn't", false, HomeActivity.rebuildFor(true, true, "a", "a", null));
        eq("nothing built doesn't", false, HomeActivity.rebuildFor(true, true, null, null, "b"));
    }

    static void restoreValues() {
        long now = 1_800_000_000_000L;
        eq("future look time becomes now", now, Backup.setAt(now + 86_400_000L, now));
        eq("past look time kept", now - 5, Backup.setAt(now - 5, now));
        eq("negative look time becomes 0", 0L, Backup.setAt(-7, now));
        StringBuilder longTown = new StringBuilder();
        for (int i = 0; i < 100; i++) longTown.append('x');
        eq("town capped at 60", 60, Backup.city(longTown.toString()).length());
        eq("town on one line", "North Bay", Backup.city("North\nBay"));
        eq("town trimmed", "Oslo", Backup.city("  Oslo  "));
        eq("fahrenheit kept", "fahrenheit", Backup.units("fahrenheit"));
        eq("Fahrenheit any case", "fahrenheit", Backup.units(" Fahrenheit "));
        eq("celsius kept", "celsius", Backup.units("celsius"));
        eq("odd units become celsius", "celsius", Backup.units("kelvin"));
        eq("no units become celsius", "celsius", Backup.units(null));
        eq("real end date", true, Backup.dateOk("2027-01-31"));
        eq("no 31 February", false, Backup.dateOk("2027-02-31"));
        eq("not a date", false, Backup.dateOk("next week"));
        eq("short date refused", false, Backup.dateOk("2027-1-5"));
        eq("no date", false, Backup.dateOk(null));
        eq("five-digit year refused", false, Backup.dateOk("+12027-01-01"));
        eq("wallpaper minutes at least 1", 1, Backup.minutes(0));
        eq("wallpaper minutes at most a day", 1440, Backup.minutes(99_999_999_999L));
        eq("wallpaper minutes kept", 15, Backup.minutes(15));
        java.util.List<String> many = new java.util.ArrayList<>();
        for (int i = 0; i < 100; i++) many.add("app" + i);
        eq("list capped", 80, Backup.capList(many, 80).size());
        eq("list order kept", "app0", Backup.capList(many, 80).get(0));
        StringBuilder huge = new StringBuilder();
        for (int i = 0; i < 300; i++) huge.append('a');
        eq("over-long entry dropped", java.util.Arrays.asList("a", "b"),
                Backup.capList(java.util.Arrays.asList("a", huge.toString(), "b"), 80));
        eq("255-character entry kept", 1, Backup.capList(java.util.Arrays.asList(huge.substring(0, 255)), 80).size());
        eq("null entry dropped", java.util.Arrays.asList("a"), Backup.capList(java.util.Arrays.asList("a", null), 80));
        eq("input name capped at 40", 40, Backup.inputName(huge.toString()).length());
        eq("input name on one line", "TV box", Backup.inputName("TV\nbox"));
    }

    static void posterHosts() {
        eq("trailing-dot localhost refused", true, Posters.refusedHost("localhost."));
        eq("name under localhost refused", true, Posters.refusedHost("foo.localhost"));
        eq("local name refused", true, Posters.refusedHost("printer.local"));
        eq("hex address refused", true, Posters.refusedHost("0x7f.1"));
        eq("octal address refused", true, Posters.refusedHost("0177.0.0.1"));
        eq("one-number address refused", true, Posters.refusedHost("2130706433"));
        eq("upper-case hex refused", true, Posters.refusedHost("0X7F.0.0.1"));
        eq("name with no dot refused", true, Posters.refusedHost("nas"));
        eq("trailing dot refused", true, Posters.refusedHost("images.example.com."));
        eq("empty part refused", true, Posters.refusedHost("a..example.com"));
        eq(".lan refused", true, Posters.refusedHost("tv.lan"));
        eq(".internal refused", true, Posters.refusedHost("cdn.internal"));
        eq(".home.arpa refused", true, Posters.refusedHost("nas.home.arpa"));
        eq("upper-case .LOCAL refused", true, Posters.refusedHost("Printer.LOCAL"));
        eq("number part in a name fine", false, Posters.refusedHost("1.example.com"));
        eq("hex-looking name fine", false, Posters.refusedHost("0xcafe.example.com"));
        eq("redirect to a public https name", "https://cdn.example.com/p.jpg",
                Posters.nextHop("https://a.example.com/x", 302, "https://cdn.example.com/p.jpg"));
        eq("relative redirect read against the page", "https://a.example.com/img/p.jpg",
                Posters.nextHop("https://a.example.com/x/y", 301, "/img/p.jpg"));
        eq("redirect to plain http refused", null, Posters.nextHop("https://a.example.com/x", 302, "http://cdn.example.com/p.jpg"));
        eq("redirect to a home address refused", null, Posters.nextHop("https://a.example.com/x", 307, "https://192.168.0.1/p.jpg"));
        eq("redirect to a local name refused", null, Posters.nextHop("https://a.example.com/x", 308, "https://nas.local/p.jpg"));
        eq("not a redirect code", null, Posters.nextHop("https://a.example.com/x", 200, "https://cdn.example.com/p.jpg"));
        eq("redirect without Location", null, Posters.nextHop("https://a.example.com/x", 302, null));
        eq("first address fetched", true, Posters.mayFetch(0));
        eq("third redirect followed", true, Posters.mayFetch(3));
        eq("fourth redirect refused", false, Posters.mayFetch(4));
        eq("time left counts down", 1500, NotesLink.Deadline.left(1000, 2500));
        eq("no time left after the deadline", 0, NotesLink.Deadline.left(3000, 2500));
        eq("no time left at the deadline", 0, NotesLink.Deadline.left(2500, 2500));
        eq("read before the deadline works", 7, deadlineRead(System.currentTimeMillis() + 60000));
        eq("read after the deadline refused", -2, deadlineRead(System.currentTimeMillis() - 1000));
        eq("read at the deadline refused", -2, deadlineRead(System.currentTimeMillis()));
        eq("one read waits the time left", 1200, NotesLink.Deadline.readWait(1200));
        eq("one read waits at most 5 s", 5000, NotesLink.Deadline.readWait(9000));
        eq("silent phone cut at the deadline", "timed out", silentSocket());
        eq(".home refused", true, Posters.refusedHost("router.home"));
        eq(".box refused", true, Posters.refusedHost("fritz.box"));
        eq(".corp refused", true, Posters.refusedHost("files.corp"));
        eq(".localdomain refused", true, Posters.refusedHost("nas.localdomain"));
        eq(".intranet refused", true, Posters.refusedHost("wiki.intranet"));
        eq("homebox.example.com fine", false, Posters.refusedHost("homebox.example.com"));
        String[] home = { "10.0.0.1", "172.16.0.1", "172.31.255.255", "192.168.1.1", "127.0.0.1", "169.254.1.1",
                "100.64.0.1", "100.127.255.255", "0.0.0.0", "224.0.0.1", "255.255.255.255", "::1", "::", "fe80::1",
                "febf::1", "fd00::1", "fc00::1", "ff02::1" };
        for (String a : home) eq("home address " + a, true, Posters.homeAddress(ip(a)));
        String[] outside = { "8.8.8.8", "172.32.0.1", "172.15.0.1", "100.128.0.1", "100.63.255.255", "192.169.0.1",
                "11.0.0.1", "2001:4860:4860::8888", "fec0::1", "fe00::1" };
        for (String a : outside) eq("public address " + a, false, Posters.homeAddress(ip(a)));
        byte[] mapped = new byte[16];
        mapped[10] = (byte) 0xff; mapped[11] = (byte) 0xff; mapped[12] = (byte) 192; mapped[13] = (byte) 168; mapped[15] = 1;
        eq("IPv4-mapped home address", true, Posters.homeAddress(mapped));
        mapped[12] = 8; mapped[13] = 8; mapped[14] = 8; mapped[15] = 8;
        eq("IPv4-mapped public address", false, Posters.homeAddress(mapped));
        eq("public IPv6 ending like a mapped home address", false, Posters.homeAddress(ip("2001:db8::ffff:c0a8:1")));
        eq("IPv4-compatible home address", true, Posters.homeAddress(ip("::192.168.0.1")));
        eq("IPv4-compatible public address", false, Posters.homeAddress(ip("::8.8.8.8")));
        eq("NAT64 home address", true, Posters.homeAddress(ip("64:ff9b::c0a8:1")));
        eq("NAT64 public address", false, Posters.homeAddress(ip("64:ff9b::808:808")));
        eq("6to4 home address", true, Posters.homeAddress(ip("2002:c0a8:1::1")));
        eq("6to4 public address", false, Posters.homeAddress(ip("2002:808:808::1")));
        eq("192.0.0.x refused", true, Posters.homeAddress(ip("192.0.0.8")));
        eq("192.0.2.x public", false, Posters.homeAddress(ip("192.0.2.1")));
        eq("198.18/15 refused", true, Posters.homeAddress(ip("198.19.0.1")));
        eq("198.20 public", false, Posters.homeAddress(ip("198.20.0.1")));
        eq("no address", true, Posters.homeAddress(null));
        eq("odd-length address", true, Posters.homeAddress(new byte[5]));
    }

    public static void main(String[] args) {
        clean();
        ago();
        todo();
        looks();
        updates();
        watchNext();
        offSwitch();
        updateGate();
        System.out.println(run + " checks, " + failed + " failed");
        System.exit(failed == 0 ? 0 : 1);
    }

    private static void eq(String what, Object want, Object got) {
        run++;
        if (want == null ? got == null : want.equals(got)) return;
        failed++;
        System.out.println("FAIL " + what + ": wanted [" + want + "] got [" + got + "]");
    }

    private static void clean() {
        eq("clean null", "", NotesStore.clean(null, 10));
        eq("clean trims", "hi", NotesStore.clean("  hi \t", 10));
        eq("clean drops control chars", "ab", NotesStore.clean("a\u0007b", 10));
        eq("clean drops right-to-left override", "ab", NotesStore.clean("a‮b", 10));
        eq("clean drops zero-width space", "ab", NotesStore.clean("a​b", 10));
        eq("clean keeps emoji joiner", "👨‍👩", NotesStore.clean("👨‍👩", 10));
        eq("clean turns CRLF into LF", "a\nb", NotesStore.clean("a\r\nb", 10));
        eq("clean keeps 2 new lines", "a\n\nb", NotesStore.clean("a\n\nb", 10));
        eq("clean caps new lines at 2", "a\n\nb", NotesStore.clean("a\n\n\n\n\nb", 10));
        eq("clean: spaces don't reset blank lines", "a\n \n b", NotesStore.clean("a\n \n \nb", 20));
        eq("clean caps length", "abc", NotesStore.clean("abcdef", 3));
        eq("clean caps by characters, not halves of emoji", "😀😀",
                NotesStore.clean("😀😀😀", 2));
        eq("clean trims after cutting", "ab", NotesStore.clean("ab cd", 3));
    }

    private static void ago() {
        long now = System.currentTimeMillis(), min = 60_000L;
        eq("ago now", "just now", NotesStore.ago(now));
        eq("ago future", "just now", NotesStore.ago(now + 10 * min));
        eq("ago 5 min", "5 min ago", NotesStore.ago(now - 5 * min - 1000));
        eq("ago 3 h", "3 h ago", NotesStore.ago(now - 3 * 60 * min - 1000));
        eq("ago 1 day", "yesterday", NotesStore.ago(now - 25 * 60 * min));
        eq("ago 3 days", "3 days ago", NotesStore.ago(now - 3 * 24 * 60 * min - 1000));
    }

    private static TodoStore.Item item(String id, String text, boolean done) {
        return new TodoStore.Item(id, text, "", 1, done ? 2 : 0);
    }

    private static String id(TodoStore.Item i) { return i == null ? null : i.id; }

    private static void todo() {
        List<TodoStore.Item> l = new ArrayList<>(Arrays.asList(
                item("1", "Buy milk", false),
                item("2", "Buy bread", false),
                item("3", "Walk the dog", false),
                item("4", "Pay rates", true),
                item("5", "milk", false)));
        eq("left counts open items", 4, TodoStore.left(l));
        eq("match exact, any case", "5", id(TodoStore.match(l, "MILK")));
        eq("match one partial", "3", id(TodoStore.match(l, "dog")));
        eq("match: several partials is no match", null, id(TodoStore.match(l, "buy")));
        eq("match: partial under 3 letters is no match", null, id(TodoStore.match(l, "do")));
        eq("match skips ticked items", null, id(TodoStore.match(l, "pay rates")));
        eq("match trims", "3", id(TodoStore.match(l, "  walk the dog ")));
        eq("match empty", null, id(TodoStore.match(l, " ")));
        eq("match null", null, id(TodoStore.match(l, null)));
        long midnight = TodoStore.today();
        java.util.Calendar k = java.util.Calendar.getInstance();
        k.setTimeInMillis(midnight);
        eq("today is midnight", 0, k.get(java.util.Calendar.HOUR_OF_DAY) + k.get(java.util.Calendar.MINUTE)
                + k.get(java.util.Calendar.SECOND) + k.get(java.util.Calendar.MILLISECOND));
        eq("today is not in the future", true, midnight <= System.currentTimeMillis());
    }

    private static void looks() {
        eq("old OLED name maps to expressive", "expressive", Config.alias("oled"));
        eq("other names unchanged", "glass", Config.alias("glass"));
        eq("big is a look", true, Config.isTheme("big"));
        eq("oled is not a look", false, Config.isTheme("oled"));
        eq("null is not a look", false, Config.isTheme(null));
        eq("every look has a name", Config.THEMES.length, Config.THEME_NAMES.length);
        eq("card looks list has every look", Config.THEMES.length, NotesStore.LOOKS.length);
        for (String t : Config.THEMES) eq("card looks list has " + t, true, Arrays.asList(NotesStore.LOOKS).contains(t));
        eq("card look names match", NotesStore.LOOKS.length, NotesStore.LOOK_NAMES.length);
        for (int i = 0; i < NotesStore.LOOKS.length; i++) {
            String t = NotesStore.LOOKS[i];
            int j = Arrays.asList(Config.THEMES).indexOf(t);
            eq("same name for " + t, j < 0 ? null : Config.THEME_NAMES[j], NotesStore.LOOK_NAMES[i]);
        }
    }

    private static void updates() {
        eq("1.10 is newer than 1.9", true, Updater.newer("v1.10", "1.9"));
        eq("1.2 is not newer than 1.2", false, Updater.newer("v1.2", "1.2"));
        eq("1.2 equals 1.2.0", 0, Updater.compare("1.2", "1.2.0"));
        eq("1.0 is not newer than 1.2", false, Updater.newer("v1.0", "1.2"));
        eq("1.2.1 is newer than 1.2", true, Updater.newer("1.2.1", "1.2"));
        eq("test tail ignored", 0, Updater.compare("1.2.1-test", "1.2.1"));
        eq("no number is never newer", false, Updater.newer("latest", "1.0"));
        eq("null is never newer", false, Updater.newer(null, "1.0"));
        eq("huge part refused", false, Updater.newer("v9999999.0", "1.0"));
        String ok = Updater.DOWNLOAD_PREFIX + "v1.3/M-o-nAr-c-h-1.3.apk";
        eq("own release link ok", true, Updater.okUrl(ok));
        eq("other repo refused", false, Updater.okUrl("https://github.com/someone/tv-home/releases/download/v1.3/M-o-nAr-c-h-1.3.apk"));
        eq("plain http refused", false, Updater.okUrl(ok.replace("https:", "http:")));
        eq("dot-dot refused", false, Updater.okUrl(Updater.DOWNLOAD_PREFIX + "v1.3/../x.apk"));
        eq("dot-dot out of the tag folder refused", false, Updater.okUrl(Updater.DOWNLOAD_PREFIX + "../M-o-nAr-c-h-1.3.apk"));
        eq("dot-dot inside a name refused", false, Updater.okUrl(Updater.DOWNLOAD_PREFIX + "v1.3/M-o-nAr-c-h-1..3.apk"));
        eq("encoded dot-dot refused", false, Updater.okUrl(Updater.DOWNLOAD_PREFIX + "%2e%2e/M-o-nAr-c-h-1.3.apk"));
        eq("double slash refused", false, Updater.okUrl(Updater.DOWNLOAD_PREFIX + "v1.3//M-o-nAr-c-h-1.3.apk"));
        eq("query refused", false, Updater.okUrl(ok + "?x=1.apk"));
        eq("extra folder refused", false, Updater.okUrl(Updater.DOWNLOAD_PREFIX + "v1.3/a/M-o-nAr-c-h-1.3.apk"));
        eq("not an apk refused", false, Updater.okUrl(Updater.DOWNLOAD_PREFIX + "v1.3/M-o-nAr-c-h-1.3.zip"));
        eq("null link refused", false, Updater.okUrl(null));
        String h = "F877075131acecac2286fd9bec7660466175cbba37a4b050bbdd840a81bc6903";
        eq("digest read", h.toLowerCase(), Updater.sha("sha256:" + h));
        eq("short digest refused", null, Updater.sha("sha256:abc"));
        eq("other hash refused", null, Updater.sha("sha512:" + h));
        eq("hex", "00ff10", Updater.hex(new byte[] {0, (byte) 255, 16}));
    }

    // Switching the Home-button helper off in TV Settings counts as the person's choice while Settings is in front
    private static void offSwitch() {
        java.util.Set<String> ans = new java.util.HashSet<>(Arrays.asList("com.android.tv.settings"));
        String tv = "com.android.tv.settings";
        eq("TV Settings main screen (no 'Activity' in its name) is Settings in front", true,
                Lock.settingsFront(false, tv, "com.android.tv.settings.MainSettings", Lock.settingsPackage(tv, ans, true)));
        eq("Settings dialog keeps Settings in front", true,
                Lock.settingsFront(true, tv, "android.app.AlertDialog", Lock.settingsPackage(tv, ans, true)));
        eq("another app's screen ends Settings in front", false,
                Lock.settingsFront(true, "com.netflix.ninja", "com.netflix.ninja.MainActivity", false));
        eq("another app's toast leaves Settings in front", true,
                Lock.settingsFront(true, "com.netflix.ninja", "android.widget.Toast$TN", false));
        eq("screensaver leaves Settings in front", true,
                Lock.settingsFront(true, "android", "com.android.internal.app.DreamActivity", false));
        eq("another app's screen not named Activity still ends Settings in front", false,
                Lock.settingsFront(true, "com.example.player", "com.example.player.SplashScreen", false));
        eq("the system UI (volume, panels) leaves Settings in front", true,
                Lock.settingsFront(true, "com.android.systemui", "com.android.systemui.volume.VolumeDialog", false));
        eq("a popup leaves Settings in front", true,
                Lock.settingsFront(true, "com.example.player", "android.widget.PopupWindow$PopupDecorView", false));
        eq("a window with no class changes nothing", true, Lock.settingsFront(true, "com.example.player", null, false));
        // 1.3.6 (TCL): TV Settings sends a FrameLayout window as it closes, after M-o-nAr-c-h's home is in front
        eq("settings closing after home doesn't mark Settings in front", false,
                Lock.settingsFront(false, tv, "android.widget.FrameLayout", Lock.settingsPackage(tv, ans, true)));
        eq("an Android dialog inside Settings keeps it", true,
                Lock.settingsFront(true, tv, "android.widget.FrameLayout", Lock.settingsPackage(tv, ans, true)));
        eq("a Settings page opened straight away marks it", true,
                Lock.settingsFront(false, tv, "com.android.tv.settings.oemlink.AccessibilitySettingsActivity", Lock.settingsPackage(tv, ans, true)));
        eq("an app answering Android's Settings screen counts", true, Lock.settingsPackage("com.tcl.tv.setup", new java.util.HashSet<>(Arrays.asList("com.tcl.tv.setup")), false));
        eq("a package named like settings still counts", true, Lock.settingsPackage("com.tcl.settings", null, false));
        eq("an ordinary app is not Settings", false, Lock.settingsPackage("com.netflix.ninja", ans, false));
        eq("no package is not Settings", false, Lock.settingsPackage(null, ans, true));
    }

    // While Android's update confirm screen is up the stock-home redirect waits, but not after the person leaves it
    private static void updateGate() {
        String me = "com.home.tvlauncher", inst = "com.google.android.packageinstaller", stock = "com.google.android.apps.tv.launcherx";
        eq("confirm screen itself keeps the wait", true,
                UpdateActivity.stillConfirming(true, 0L, inst, "com.android.packageinstaller.PackageInstallerActivity", inst, me, stock));
        eq("stock home stirring behind keeps the wait", true,
                UpdateActivity.stillConfirming(true, 0L, stock, "com.google.android.apps.tv.launcherx.home.HomeActivity", inst, me, stock));
        eq("back on Settings > Updates keeps the wait", true,
                UpdateActivity.stillConfirming(true, 0L, me, me + ".UpdateActivity", inst, me, stock));
        eq("a dialog or toast keeps the wait", true,
                UpdateActivity.stillConfirming(true, 0L, "com.netflix.ninja", "android.widget.Toast$TN", inst, me, stock));
        eq("M-o-nAr-c-h's home ends the wait", false,
                UpdateActivity.stillConfirming(true, 0L, me, me + ".HomeActivity", inst, me, stock));
        eq("another app ends the wait", false,
                UpdateActivity.stillConfirming(true, 0L, "com.netflix.ninja", "com.netflix.ninja.MainActivity", inst, me, stock));
        eq("unknown confirm package: another app still ends the wait", false,
                UpdateActivity.stillConfirming(true, 0L, "com.netflix.ninja", "com.netflix.ninja.MainActivity", null, me, stock));
        eq("not waiting stays not waiting", false,
                UpdateActivity.stillConfirming(false, 0L, inst, "x.PackageInstallerActivity", inst, me, stock));
        eq("a window with no package keeps the wait", true,
                UpdateActivity.stillConfirming(true, 0L, null, "x.SomeActivity", inst, me, stock));
        eq("no event, 4 minutes in: still waiting", true,
                UpdateActivity.stillConfirming(true, 4 * 60 * 1000L, null, null, null, null, null));
        eq("no event, over 5 minutes: wait ends (Home that skipped M-o-nAr-c-h)", false,
                UpdateActivity.stillConfirming(true, 5 * 60 * 1000L + 1, null, null, null, null, null));
        eq("stock home after 5 minutes ends the wait", false,
                UpdateActivity.stillConfirming(true, 6 * 60 * 1000L, stock, "com.google.android.apps.tv.launcherx.home.HomeActivity", inst, me, stock));
    }

    private static void watchNext() {
        eq("season, episode and title", "S2 · E5 · The Return", WatchNext.episode("2", "5", "The Return"));
        eq("episode only", "E5", WatchNext.episode(null, "5", ""));
        eq("title only", "Pilot", WatchNext.episode("", null, "Pilot"));
        eq("nothing", "", WatchNext.episode(null, null, null));
        eq("odd long season left out", "E1", WatchNext.episode("2019-2020", "1", null));
        eq("link naming no app is fine", true, WatchNext.sameApp(null, null, "tv.app"));
        eq("link to the same app is fine", true, WatchNext.sameApp("tv.app", "tv.app", "tv.app"));
        eq("link to another app refused", false, WatchNext.sameApp("other.app", null, "tv.app"));
        eq("package of another app refused", false, WatchNext.sameApp(null, "other.app", "tv.app"));
        eq("no publisher refused", false, WatchNext.sameApp(null, null, null));
        eq("poster shrunk only to card size", 4, Posters.sample(1280, 720, 300, 170));
        eq("one more halving would be too small", 2, Posters.sample(1280, 720, 400, 200));
        eq("small poster kept", 1, Posters.sample(300, 170, 300, 170));
        eq("tall strip judged by both sides", 1, Posters.sample(300, 100000, 300, 170));
        eq("tall strip refused", true, Posters.tooBig(300, 100000, 1));
        eq("normal poster fine", false, Posters.tooBig(1280, 720, 2));
        eq("numeric host refused", true, Posters.refusedHost("192.168.0.1"));
        eq("ipv6 host refused", true, Posters.refusedHost("[::1]"));
        eq("localhost refused", true, Posters.refusedHost("localhost"));
        eq("named host fine", false, Posters.refusedHost("images.example.com"));
        posterHosts();
        restoreValues();
        deepJson();
        stampRule();
        sessionRule();
        eq("bidi in episode number cleaned", "E5", WatchNext.episode(null, "5\u202e", null));
        patch123();
    }

    /** 1.2.3: location provider per Android version, and the phone link's wrong-code count. */
    private static void patch123() {
        eq("Android 12 with fused: fused", "fused", Locator.provider(31, true, true));
        eq("Android 12 without fused: network", "network", Locator.provider(31, false, true));
        eq("Android 11 never fused", "network", Locator.provider(30, true, true));
        eq("Android 9 never fused", "network", Locator.provider(28, true, true));
        eq("Android 9 without network: none", null, Locator.provider(28, true, false));
        eq("Android 12, nothing: none", null, Locator.provider(31, false, false));
        eq("wrong code counts", 1, NotesLink.counted(0, false));
        eq("right code keeps the count", 4, NotesLink.counted(4, true));
        int w = 0;
        boolean[] family = {false, true, false, true, false, true, false, true, false};
        for (boolean right : family) w = NotesLink.counted(w, right);
        eq("five wrong codes between right ones add up", true, w >= NotesLink.MAX_WRONG);
        pushLines();
        privateStorage();
        patch124();
        patch125();
        patch126();
        patch127();
        patch128();
        patch130();
        patch131();
        patch132();
        patch133();
        patch134();
        patch136();
        splash();
        eq("no code: not counted", false, NotesLink.counts(null, null));
        eq("code from the TV's page: counted", true, NotesLink.counts("1234", "same-origin"));
        eq("code from curl (no fetch header): counted", true, NotesLink.counts("1234", null));
        eq("typed in the address bar: counted", true, NotesLink.counts("1234", "none"));
        eq("another website: not counted", false, NotesLink.counts("1234", "cross-site"));
        eq("same site, other origin: not counted", false, NotesLink.counts("1234", "same-site"));
        eq("weather: no wait before the first try", 0L, HomeActivity.retryAfter(0));
        eq("weather: 1 min after one failure", 60_000L, HomeActivity.retryAfter(1));
        eq("weather: 2 min after two", 120_000L, HomeActivity.retryAfter(2));
        eq("weather: 16 min after five", 960_000L, HomeActivity.retryAfter(5));
        eq("weather: never more than 30 min", 1_800_000L, HomeActivity.retryAfter(6));
        eq("weather: still 30 min after many", 1_800_000L, HomeActivity.retryAfter(400));
    }

    private static java.util.Map<String, String> sources() {
        java.util.Map<String, String> m = new java.util.TreeMap<>();
        java.io.File[] fs = new java.io.File(System.getProperty("src", "src/com/home/tvlauncher")).listFiles((d, n) -> n.endsWith(".java"));
        if (fs != null) for (java.io.File f : fs) {
            try { m.put(f.getName(), new String(java.nio.file.Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8).replace("\r\n", "\n")); }
            catch (java.io.IOException e) { throw new RuntimeException(e); }
        }
        return m;
    }

    private static String read(String file) { String s = sources().get(file); return s == null ? "" : s; }

    /** Every match of the pattern in the app's sources as "File: text", except in {@code skip}. */
    private static String grepSources(String regex, String skip) {
        java.util.regex.Pattern p = java.util.regex.Pattern.compile(regex);
        StringBuilder b = new StringBuilder();
        for (java.util.Map.Entry<String, String> e : sources().entrySet()) {
            if (e.getKey().equals(skip)) continue;
            java.util.regex.Matcher m = p.matcher(e.getValue());
            while (m.find()) b.append(e.getKey()).append(": ").append(m.group().replace('\n', ' ')).append("; ");
        }
        return b.toString();
    }

    static final String[] LOOKS = {"glass", "appletv", "dock", "minimal", "spotlight", "sidebar", "big", "expressive", "slate"};

    /** 1.3.0: design items. */
    private static void patch130() {
        // each look its own colours: no two looks share accent and card fill
        java.util.Set<String> seen = new java.util.HashSet<>(), accents = new java.util.HashSet<>();
        for (String t : LOOKS) {
            LookStyle s = LookStyle.of(t);
            seen.add(Integer.toHexString(s.accent) + "/" + Integer.toHexString(s.fill));
            accents.add(Integer.toHexString(s.accent));
        }
        eq("colours: every look has its own accent", LOOKS.length, accents.size());
        eq("colours: every look has its own accent and card", LOOKS.length, seen.size());
        // the notes card a quarter smaller: width and height budget
        eq("card: Glass 600 wide before, 450 now", 450, CardLooks.width("glass", true, true));
        eq("card: Top Shelf with one part 600 before, 450 now", 450, CardLooks.width("appletv", true, false));
        eq("card: Glass height 560 before, 420 now", 420, CardLooks.budget("glass"));
        eq("card: never shorter than 80", 80, CardLooks.budget("expressive"));
        eq("card: Minimal 1400 wide before, 1050 now", 1050, CardLooks.place("minimal")[1]);
        // text: never under 16 sp, all through one helper
        eq("text: 10 sp asked, 16 given", 16f, Ui.sp(10));
        eq("text: 20 sp kept", 20f, Ui.sp(20));
        eq("text: 24 grid px asked, 32 given", 32f, Ui.gridPx(24));
        eq("text: 40 grid px kept", 40f, Ui.gridPx(40));
        eq("text: sources scanned", true, sources().size() > 40);
        eq("text: sizes set only by the helper", "", grepSources("\\.setTextSize\\(", "Ui.java"));
        eq("text: no literal size under 16 sp", "", grepSources("\\b(text|Ui\\.size)\\([^;]*?,\\s*([0-9]|1[0-5])(\\.[0-9]+)?f?\\s*[,)]", null));
        eq("text: no card or Sources size under 32 grid px", "", grepSources("\\b(t|body|caps|who)\\((a, )?[^;]*?,\\s*([0-9]|[12][0-9]|3[01])(\\.[0-9]+)?f?\\s*,\\s*\"", null));
        // app and show names on two lines in every look that shows them under tiles
        for (String f : new String[]{"BigTilesLayout.java", "MinimalLayout.java", "SidebarLayout.java", "Tiles.java", "HomeActivity.java"})
            eq("names: two lines in " + f, true, read(f).contains("Ui.twoLines("));
        // smooth corners: no outline clip switched on for tiles that tilt (Top Shelf, Cinema)
        for (String f : new String[]{"AppleTvLayout.java", "SpotlightLayout.java"})
            eq("corners: no outline clip on tilting tiles in " + f, false, read(f).contains("setClipToOutline(true)"));
        eq("corners: the sheen draws while it sweeps", true, AppleTvLayout.Sheen.visible(0f));
        eq("corners: the sheen draws nothing when off", false, AppleTvLayout.Sheen.visible(AppleTvLayout.Sheen.OFF));
        eq("corners: the sheen draws nothing at the end", false, AppleTvLayout.Sheen.visible(1f));
        // Continue watching in every look: its own free space, never over the notes card, kept while loading
        for (String l : LOOKS) {
            int[] at = WatchRow.place(l);
            if ("big".equals(l)) { eq("watch: Big Tiles has the row in its own layout", null, at); continue; }
            if ("minimal".equals(l)) { eq("watch: Minimal has no row (1.3.6: words without pictures)", null, at); continue; }
            eq("watch: " + l + " has a place", true, at != null);
            int[] b = WatchRow.box(at);
            eq("watch: " + l + " row is on the screen", true, b[0] >= 0 && b[1] >= 0 && b[2] <= 1920 && b[3] <= 1080);
            eq("watch: " + l + " row clear of the notes card", false, overlap(b, cardBox(l)));
            eq("watch: " + l + " row fits a card", true, WatchRow.fits(at[3], at[4] - 48 * at[6]) >= 1);
        }
        String big = read("BigTilesLayout.java");
        eq("watch: Big Tiles' row is the last one (Consoles never moves)", true,
                big.indexOf("heading(\"CONTINUE WATCHING\")") > big.indexOf("heading(\"CONSOLES\")") && big.indexOf("heading(\"CONSOLES\")") > 0);
        eq("watch: space kept while empty or loading", true, WatchRow.reserves(true, WatchRow.place("glass")));
        eq("watch: no space when the list can't be read", false, WatchRow.reserves(false, WatchRow.place("glass")));
        eq("watch: no space in a look without a place", false, WatchRow.reserves(true, null));
        eq("watch: an end-aligned box measures from the right", 1920 - 80 - 400,
                WatchRow.box(new int[]{android.view.Gravity.BOTTOM | android.view.Gravity.END, 80, 80, 400, 100, 0, 0})[0]);
        eq("watch: two cards fit 860 at 102 high", 2, WatchRow.fits(860, 102));
        eq("watch: the list is not read on the main thread (no direct load in the looks)", "",
                grepSources("WatchNext\\.load\\(", "WatchRow.java"));
        eq("names: no app label forced to one line", "", grepSources("setText\\(label\\);(?:[^\\n]*\\n){0,5}[^\\n]*setSingleLine\\(true\\)", "Essentials.java")); // the bar's words are not app names
        // an icon tile 84 high (All apps) keeps room for its icon, 6 padding and two 16 sp lines (about 21 each)
        eq("names: icon leaves two lines in an 84 high tile", true, Tiles.iconFor(84) + 6 + 2 * 21 <= 84);
        eq("names: full icon in a tall tile", 52, Tiles.iconFor(200));
        // Big Tiles fills its row once per build: something watched since has to rebuild it
        eq("watch: Big Tiles rebuilds when the list changes", true,
                read("ThemeLayout.java").matches("(?s).*\"big\"\\.equals\\(look\\)\\) s\\.append\\(\"\\|w\"\\)\\.append\\(WatchNext\\.signature.*"));
        eq("names: no tile name forced to one line", "", grepSources("TextView (label|name) = text\\((it\\.name|line),[^\\n]*\\n[^\\n]*setSingleLine\\(true\\)", null));
    }

    /** 1.3.1: a look change must not keep the old screen in memory. */
    private static void patch131() {
        // recreate() keeps the window, so a window listener that is not taken off again outlives the screen (TV: one
        // more HomeActivity per look change). Only FocusWatch and the notes card add them, both tied to attach/detach.
        StringBuilder where = new StringBuilder(), unpaired = new StringBuilder();
        String[] kinds = {"OnGlobalLayoutListener(", "OnScrollChangedListener(", "OnGlobalFocusChangeListener("};
        for (java.util.Map.Entry<String, String> e : sources().entrySet()) {
            String code = e.getValue().replaceAll("(?m)//[^\\n]*", "");
            boolean allowed = e.getKey().equals("FocusWatch.java") || e.getKey().equals("NoteCard.java");
            for (String k : kinds) {
                int add = count(code, ".add" + k), remove = count(code, ".remove" + k);
                if (add > 0 && !allowed) where.append(e.getKey()).append(":add").append(k).append(' ');
                if (add > remove && !e.getKey().equals("FocusWatch.java")) unpaired.append(e.getKey()).append(":").append(k).append(' ');
            }
        }
        eq("memory: window listeners only through FocusWatch or the notes card", "", where.toString());
        eq("memory: every window listener is taken off again", "", unpaired.toString());
        eq("memory: the bar uses FocusWatch", true, read("Essentials.java").contains("FocusWatch.on(root,"));
        eq("memory: the Glass dock uses FocusWatch", true, read("HomeActivity.java").contains("FocusWatch.on(root,"));
        eq("memory: FocusWatch takes the listener off on detach", true, read("FocusWatch.java").matches(
                "(?s).*onViewDetachedFromWindow\\(View (\\w+)\\)\\s*\\{\\s*\\1\\.getViewTreeObserver\\(\\)\\s*\\.\\s*removeOnGlobalFocusChangeListener\\(l\\);.*"));
        // the notes card: off through the card's own window while it is still on it (its content, child 0, has
        // already left by then), and on at once when refresh() adds it to a box that is already on screen
        String card = read("NoteCard.java");
        eq("memory: notes card takes its listeners off through the card", true, card.matches(
                "(?s).*onViewDetachedFromWindow\\(View v\\)\\s*\\{\\s*android\\.view\\.ViewTreeObserver o = v\\.getViewTreeObserver\\(\\);"
                + "\\s*o\\.removeOnGlobalLayoutListener\\(layout\\);\\s*o\\.removeOnScrollChangedListener\\(scroll\\);\\s*o\\.removeOnGlobalFocusChangeListener\\(focus\\);.*"));
        eq("memory: notes card puts them on through the card", true, card.contains("android.view.ViewTreeObserver o = card.getViewTreeObserver();"));
        eq("memory: notes card added to a shown box still gets them", true, card.contains("if (card.isAttachedToWindow()) on.run();"));
        eq("memory: no window observer kept from before the screen is up", "", grepSources("ViewTreeObserver \\w+ = content\\.getViewTreeObserver", null));
    }

    /** 1.3.2: the phone link keeps its code for a moment; photos are decoded off the main thread. */
    private static void patch132() {
        // voice input or the screensaver covers Notes (onStop, onStart): a connected phone keeps its code
        long t = 1_000_000L, off = t + NotesLink.MAX_ON_MS;
        eq("link: kept for 5 minutes", 300_000L, NotesLink.KEEP_MS);
        eq("link: back within a minute keeps the code", true, NotesLink.keeps(t, off, t + 60_000));
        eq("link: back at 5 minutes keeps it", true, NotesLink.keeps(t, off, t + NotesLink.KEEP_MS));
        eq("link: back later gets a new code", false, NotesLink.keeps(t, off, t + NotesLink.KEEP_MS + 1));
        eq("link: never past its 15-minute end", false, NotesLink.keeps(t, t + 30_000, t + 30_000));
        eq("link: not paused while on: new code", false, NotesLink.keeps(0, off, 60_000));
        eq("link: clock went back: new code", false, NotesLink.keeps(t, off, t - 1));
        String notes = read("NotesActivity.java"), onStart = body(notes, "protected void onStart()");
        eq("link: Notes reopens the link on start", true, onStart.contains("link.reopen();"));
        eq("link: Notes makes no fresh code on start", false, onStart.contains("link.start()"));
        eq("link: Notes pauses the link on stop", true, body(notes, "protected void onStop()").contains("link.pause("));
        String link = read("NotesLink.java"), pause = body(link, "synchronized void pause("), open = body(link, "private synchronized boolean open(");
        eq("link: pause keeps the wrong-code count", true, pause.contains("keptWrong = opening.wrong.get()"));
        eq("link: pause keeps nothing once the link was off", true, pause.contains("else keptAt = 0;"));
        eq("link: a kept code keeps its count", true, open.contains("opening.wrong.set(wrongSoFar);"));
        eq("link: a kept code keeps its end time", true, open.contains("offAt = useOffAt;"));
        eq("link: switching on by hand gives a fresh code", true, body(link, "synchronized boolean start()").contains("keptAt = 0;"));
        eq("link: reopen asks keeps()", true, body(link, "synchronized boolean reopen()").contains("if (!keeps(at, keptOffAt,"));
        // Glass: the first picture too is decoded in the background; a rebuilt screen shows the one from before
        String home = read("HomeActivity.java"), upd = body(home, "private void updateWallpaper(");
        eq("wallpaper: never decoded on the main thread", false, upd.contains("work.run()"));
        eq("wallpaper: always in the background", true, upd.matches("(?s).*wallpaperBusy = true;\\s*WALLPAPER\\.execute\\(work\\);\\s*\\}"));
        eq("wallpaper: busy always cleared", true, upd.matches("(?s).*finally \\{\\s*runOnUiThread\\(\\(\\) -> wallpaperBusy = false\\);.*"));
        eq("wallpaper: a rebuilt screen shows the kept picture", true, upd.contains("showWallpaper(keptPic, keptBlur, keptKey);"));
        eq("wallpaper: a rebuilt screen doesn't skip a picture", true, upd.contains("advance = false;"));
        eq("wallpaper: the shown picture is kept", true, body(home, "private void showWallpaper(").contains("keptPic = full; keptBlur = blur; keptKey = key;"));
        eq("wallpaper: other looks let it go", true, home.contains("} else dropKeptWallpaper();"));
        // screensaver: each photo decoded in the background, dropped if the screensaver stopped meanwhile
        String dream = read("TvHomeDream.java"), next = body(dream, "private void showNext()");
        int bg = next.indexOf("DECODE.execute(");
        eq("dream: photos decoded in the background", true, bg > 0 && next.indexOf("Wallpapers.cover(") > bg);
        eq("dream: the built-in picture too", true, bg > 0 && next.indexOf("Wallpapers.fallback(") > bg);
        eq("dream: no photo decoded anywhere else", 1, count(dream, "Wallpapers.cover("));
        eq("dream: stopping drops a photo still loading", true, body(dream, "public void onDreamingStopped()").contains("dreamRun++;"));
        eq("dream: shown only in the same run", true, next.contains("if (stillDreaming(run, dreamRun)) swapIn("));
        eq("dream: same run shown", true, TvHomeDream.stillDreaming(3, 3));
        eq("dream: after a stop dropped", false, TvHomeDream.stillDreaming(3, 4));
    }

    /** 1.3.3: the re-audit's app findings (restore asks on the TV, Watch Next refreshes, the push token stays home). */
    private static void patch133() {
        // a phone's restore waits for a yes on the TV
        long t = 1_000_000L;
        eq("ask: still waiting before the end", "waiting", NotesLink.state("waiting", t, t));
        eq("ask: nobody answered in time", "expired", NotesLink.state("waiting", t, t + 1));
        eq("ask: a yes being put in doesn't expire", "applying", NotesLink.state("applying", t, t + 999_999));
        eq("ask: an answer stays", "refused", NotesLink.state("refused", t, t + 999_999));
        eq("ask: 2 minutes", 120_000L, NotesLink.ASK_MS);
        eq("ask: waiting holds the TV", true, NotesLink.busy("waiting"));
        eq("ask: putting in holds the TV", true, NotesLink.busy("applying"));
        eq("ask: expired frees it", false, NotesLink.busy("expired"));
        eq("ask: done frees it", false, NotesLink.busy("done"));
        String link = read("NotesLink.java"), route = body(link, "if (restore) {");
        eq("ask: the phone's file is only checked, not put in", true, route.contains("Backup.Checked k = Backup.read(") && !route.contains("Backup.restore(") && !route.contains("Backup.apply("));
        eq("ask: the phone is told to wait (202)", true, route.contains("send(c, 202, "));
        eq("ask: one at a time", true, route.contains("busy(state(now.state, now.until, System.currentTimeMillis()))") && route.contains("send(c, 409, "));
        eq("ask: the TV is asked", true, route.contains("if (onAsk != null) onAsk.run();"));
        String answer = body(link, "void answer(Asked a, boolean yes)");
        eq("ask: only the TV's yes puts it in", true, answer.contains("Backup.apply(app, a.backup)") && count(link, "Backup.apply(") == 1);
        eq("ask: an old or expired question can't be answered", true, answer.contains("a != asked || !\"waiting\".equals(state(a.state, a.until, System.currentTimeMillis()))"));
        String stopped = body(link, "synchronized void stop(String reason)");
        eq("ask: an unanswered one is dropped when the link stops", true, stopped.contains("if (a != null && \"waiting\".equals(a.state)) { a.state = \"refused\"; asked = null; }"));
        eq("ask: one being put in is kept, so the phone learns how it went", 1, count(stopped, "asked = null;"));
        eq("ask: none starts on a link that just stopped", true, route.indexOf("if (!owns(opening, op)) return;") > route.indexOf("synchronized (this) {") && route.indexOf("if (!owns(opening, op)) return;") < route.indexOf("asked = new Asked("));
        eq("ask: older phone browsers still poll", true, raw("notes_app_js.js").contains("signal: AbortSignal.timeout ? AbortSignal.timeout(5000) : undefined,"));
        String notes = read("NotesActivity.java"), ask = body(notes, "private void askRestore()");
        eq("ask: the TV's question has No focused", true, ask.contains("d.getButton(android.app.AlertDialog.BUTTON_NEGATIVE).requestFocus();"));
        eq("ask: Back means no", true, ask.contains(".setOnCancelListener(x -> link.answer(a, false))"));
        eq("ask: the link warns it's for home Wi-Fi", true, body(notes, "private void showLink()").contains("text(TRUSTED_WIFI,"));
        eq("ask: the phone page waits for the answer", true, raw("notes_app_js.js").contains("while (state === 'waiting' || state === 'applying')"));
        // Watch Next: a new picture or link for the same show refreshes the row
        WatchNext.Item a = new WatchNext.Item(), b = new WatchNext.Item();
        a.pkg = b.pkg = "app"; a.title = b.title = "Show"; a.sub = b.sub = "E1"; a.art = b.art = "art1"; a.link = b.link = "link1";
        java.util.List<WatchNext.Item> la = java.util.Collections.singletonList(a), lb = java.util.Collections.singletonList(b);
        eq("watch: same item, same signature", WatchRow.signature(la), WatchRow.signature(lb));
        b.art = "art2";
        eq("watch: new picture refreshes the row", false, WatchRow.signature(la).equals(WatchRow.signature(lb)));
        b.art = "art1"; b.link = "link2";
        eq("watch: new link refreshes the row", false, WatchRow.signature(la).equals(WatchRow.signature(lb)));
        eq("watch: Big Tiles' stamp has picture and link", true, body(read("WatchNext.java"), "static String signature(Context c").contains("+ '|' + q.getString(5) + '|' + q.getString(6) + '|' + q.getString(7)"));
        // the push token: never in a backup, never sent on to another server
        eq("token: left out of the text", "{\"push\":{\"topic\":\"t\",\"token\":\"(left out)\"}}", Backup.withoutToken("{\"push\":{\"topic\":\"t\",\"token\":\"tk_secret\"}}"));
        eq("token: spaces and escapes", "{ \"token\" : \"(left out)\", \"x\":1}", Backup.withoutToken("{ \"token\" : \"a\\\"b\", \"x\":1}"));
        eq("token: unreadable text too", "\"token\":\"(left out)\" broken", Backup.withoutToken("\"token\":\"abc\" broken"));
        eq("token: nothing else touched", "{\"topic\":\"token\"}", Backup.withoutToken("{\"topic\":\"token\"}"));
        String make = body(read("Backup.java"), "private static JSONObject make(Context c, boolean raw)");
        eq("token: removed from the copy's settings", true, make.contains("if (push != null) push.remove(\"token\");"));
        eq("token: removed from the copy's text", true, make.contains("out.put(\"config_text\", withoutToken(text));"));
        eq("token: no redirects with it", true, read("PushFeed.java").contains("h.setInstanceFollowRedirects(false);"));
    }

    /** The start-up screen: at least 1.5 s on screen, once after a restart, never over an app, and a switch. */
    private static void splash() {
        eq("splash: lifts after its shortest time", Splash.MIN_MS - 300, Splash.liftDelay(true, 10_000L, 10_300L));
        eq("splash: home a moment to draw when the time has passed", Splash.DRAW_MS, Splash.liftDelay(true, 10_000L, 15_000L));
        eq("splash: plain black cover lifts as before", Splash.DRAW_MS, Splash.liftDelay(false, 10_000L, 10_100L));
        eq("splash: no on-screen time known", Splash.DRAW_MS, Splash.liftDelay(true, 0L, 10_100L));
        eq("splash: at least a second and a half", 1500L, Splash.MIN_MS);
        eq("splash: after a restart over the home screen", true, Splash.atRestart(true, false, 40_000L, "com.home.tvlauncher", "com.home.tvlauncher", "com.google.android.apps.tv.launcherx"));
        eq("splash: after a restart over Google's home", true, Splash.atRestart(true, false, 40_000L, "com.google.android.apps.tv.launcherx", "com.home.tvlauncher", "com.google.android.apps.tv.launcherx"));
        eq("splash: after a restart, nothing in front yet", true, Splash.atRestart(true, false, 40_000L, null, "com.home.tvlauncher", null));
        eq("splash: never over an app", false, Splash.atRestart(true, false, 40_000L, "com.netflix.ninja", "com.home.tvlauncher", "com.google.android.apps.tv.launcherx"));
        eq("splash: only once", false, Splash.atRestart(true, true, 40_000L, null, "com.home.tvlauncher", null));
        eq("splash: not long after the restart", false, Splash.atRestart(true, false, Splash.RESTART_WINDOW_MS, null, "com.home.tvlauncher", null));
        eq("splash: switched off", false, Splash.atRestart(false, false, 40_000L, null, "com.home.tvlauncher", null));
        eq("splash: on unless config says no", true, new Config().splash);
        String cfg = read("Config.java"), svc = read("HomeRedirectService.java");
        eq("splash: config.json \"splash\" read with true as default", true, cfg.contains("optBoolean(\"splash\", true)"));
        eq("splash: the wake cover is the splash when switched on", true, svc.contains("Splash.make(this, Tiles.accent(this))") && svc.contains("boolean splash = cfg().splash;"));
        eq("splash: lifting waits for its shortest time", true, svc.contains("Splash.liftDelay(coverIsSplash, coverShownAt, now)"));
        eq("splash: shown after a restart when the helper starts", true, svc.contains("splashAtRestart();\n") || svc.contains("splashAtRestart();\r\n"));
        eq("splash: fades only as a see-through window", true, svc.contains("splash ? android.graphics.PixelFormat.TRANSLUCENT"));
        eq("splash: decided once per start, also when not shown", true, svc.indexOf("splashShown = true;") > svc.indexOf("boolean show = Splash.atRestart(") && svc.indexOf("splashShown = true;") < svc.indexOf("if (!show) return;"));
        eq("splash: shown before the redirect after a restart", true, svc.indexOf("splashAtRestart();") > 0 && svc.indexOf("splashAtRestart();") < svc.indexOf("if (SystemClock.elapsedRealtime() < 5 * 60 * 1000L || wasHome || updated) doRedirect();"));
        eq("splash: a broken splash still gives the black cover", true, svc.contains("catch (RuntimeException ex) { splash = false; }"));
        eq("splash: removed without a fade when the helper stops", true, svc.contains("removeCover(false);"));
        eq("splash: Google's home keeps the cover, but never for good", true, svc.contains("handler.postDelayed(uncover, COVER_MAX_MS); // but never for good"));
    }

    /** 1.3.6: a show without its picture is of no use, so it is left out, and a card whose picture fails hides. */
    private static void patch136() {
        eq("pictures: the poster first", "https://p", WatchNext.picture("https://p", "https://t"));
        eq("pictures: the thumbnail when there is no poster", "https://t", WatchNext.picture(null, "https://t"));
        eq("pictures: a blank poster counts as none", "https://t", WatchNext.picture("  ", "https://t"));
        eq("pictures: an address that can't be fetched counts as none", "content://a/t", WatchNext.picture("http://p", "content://a/t"));
        eq("pictures: a resource address counts as none", null, WatchNext.picture("android.resource://x/1", null));
        eq("pictures: neither means no picture", null, WatchNext.picture(null, " "));
        eq("pictures: neither (both missing)", null, WatchNext.picture(null, null));
        eq("pictures: a failed address waits", false, Posters.retryDue(1_000L, 1_000L + Posters.RETRY_MS - 1));
        eq("pictures: a failed address is tried again after a while", true, Posters.retryDue(1_000L, 1_000L + Posters.RETRY_MS));
        eq("pictures: an address with no failure time is tried", true, Posters.retryDue(null, 5L));
        eq("pictures: a hidden card is tried again after its address may be", true, Posters.RETRY_MS > 0 && Posters.RETRY_MS <= 10 * 60 * 1000L);
        eq("pictures: gaps when the first card hides", "[-1, 0, 24]", java.util.Arrays.toString(WatchRow.gaps(new boolean[]{false, true, true}, 24)));
        eq("pictures: gaps with a hidden card between", "[0, -1, 24]", java.util.Arrays.toString(WatchRow.gaps(new boolean[]{true, false, true}, 24)));
        eq("pictures: no gaps when nothing shows", "[-1, -1]", java.util.Arrays.toString(WatchRow.gaps(new boolean[]{false, false}, 24)));
        String wn = read("WatchNext.java");
        eq("pictures: the list leaves out shows without one", true, wn.contains("if (it.art == null) continue;"));
        eq("pictures: the rebuild stamp leaves them out too", true,
                wn.matches("(?s).*static String signature\\(Context.*picture\\(q\\.getString\\(5\\), q\\.getString\\(6\\)\\) == null\\) continue;.*"));
        eq("pictures: the look rows load through the card rule", true, read("WatchRow.java").contains("picture(a, it, pw, ph, img, c, whole);"));
        eq("pictures: Big Tiles loads through the card rule", true, read("BigTilesLayout.java").contains("WatchRow.picture(a, it, dp(TILE_W), dp(TILE_H), pic, cell, head);"));
        eq("pictures: the look rows keep their gap on the row", true, read("WatchRow.java").contains("line.setTag(new int[]{fit, CardLooks.p(a, GAP)});"));
        eq("pictures: Big Tiles keeps its gap on the row", true, read("BigTilesLayout.java").contains("wrow.setTag(new int[]{Integer.MAX_VALUE, dp(GAP - 2 * RING_GAP)});"));
        eq("pictures: retries stop after about an hour", true, WatchRow.TRIES * Posters.RETRY_MS <= 70 * 60 * 1000L && WatchRow.TRIES > 1);
        eq("pictures: no retry fetch while home is not on show", true, read("WatchRow.java").contains("if (row == null || !row.isShown()) { retryLater("));
        eq("pictures: the look rows keep spares", true, read("WatchRow.java").contains("if (i >= fit) { c.setVisibility(View.GONE); c.setTag(SPARE); }"));
    }

    /** 1.3.4: fixes from the 1.3.3 audit's review. */
    private static void patch134() {
        // wrong codes, sent through the real request handler
        NotesLink.Opening op = new NotesLink.Opening("123456", "tv:8790");
        String wrong = "GET /api/notes HTTP/1.1\r\nHost: tv:8790\r\nX-Code: 000000\r\n\r\n";
        String right = "GET /api/notes HTTP/1.1\r\nHost: tv:8790\r\nX-Code: 123456\r\n\r\n";
        String a1 = linkAnswer(op, wrong);
        eq("code: a wrong one is refused", true, a1.startsWith("HTTP/1.1 403") && a1.contains("4 tries left"));
        eq("code: and counted", 1, op.wrong.get());
        op.wrong.set(3);
        linkAnswer(op, right); // (the notes list itself needs a TV; only the count matters here)
        eq("code: a right one doesn't clear the count", 3, op.wrong.get());
        op.wrong.set(4);
        String a5 = linkAnswer(op, wrong);
        eq("code: the fifth wrong one ends it", true, a5.startsWith("HTTP/1.1 403") && !a5.contains("tries left"));
        eq("code: five counted", 5, op.wrong.get());
        String after = linkAnswer(op, right);
        eq("code: after five, even the right one is refused", true, after.startsWith("HTTP/1.1 403") && after.contains("Too many wrong codes"));
        eq("code: and not counted again", 5, op.wrong.get());
        // phones served together: the limit check, the compare and the count are one step
        String link = read("NotesLink.java");
        int lock = link.indexOf("synchronized (op) {"), limit = link.indexOf("if (op.wrong.get() >= MAX_WRONG) w = -1;"),
                cmp = link.indexOf("java.security.MessageDigest.isEqual("), cnt = link.indexOf("w = count(op.wrong, right);");
        int end = lock < 0 ? -1 : link.indexOf("\n        }\n", lock);
        eq("code: checked one at a time", true, lock > 0 && lock < limit && limit < cmp && cmp < cnt && cnt < end);
        eq("code: no check outside that step", 1, count(link, "op.wrong.get() >= MAX_WRONG"));
        // a fresh code doesn't show an earlier restore
        eq("restore: a fresh code starts clean", true, body(link, "synchronized boolean start()").contains("if (a != null && !\"applying\".equals(a.state)) asked = null;"));
        // only the TV's Settings counts as Settings
        java.util.Set<String> ans = new java.util.HashSet<>(Arrays.asList("com.android.tv.settings"));
        eq("settings: an installed app named like settings is not Settings", false, Lock.settingsPackage("com.example.mysettings", ans, false));
        eq("settings: the TV's Settings still is", true, Lock.settingsPackage("com.android.tv.settings", ans, false));
        eq("settings: a maker's own settings app that came with the TV is", true, Lock.settingsPackage("com.tcl.settings", ans, true));
        eq("settings: with no list from Android, the name still counts", true, Lock.settingsPackage("com.tcl.settings", new java.util.HashSet<>(), false));
        eq("settings: a system app not named like settings isn't", false, Lock.settingsPackage("com.tcl.tv.inputs", ans, true));
    }

    /** The first line and body of the link's answer to one request (head and body sent at once). */
    static String linkAnswer(NotesLink.Opening op, String request) {
        try (java.net.ServerSocket s = new java.net.ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress());
             java.net.Socket phone = new java.net.Socket(java.net.InetAddress.getLoopbackAddress(), s.getLocalPort());
             java.net.Socket tv = s.accept()) {
            phone.getOutputStream().write(request.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1));
            phone.getOutputStream().flush();
            tv.setSoTimeout(3000);
            new NotesLink().handle(tv, op, System.currentTimeMillis());
            tv.shutdownOutput();
            phone.setSoTimeout(2000);
            byte[] all = readAll(phone.getInputStream());
            String text = new String(all, java.nio.charset.StandardCharsets.UTF_8);
            int nl = text.indexOf("\r\n"), b = text.indexOf("\r\n\r\n");
            return (nl < 0 ? text : text.substring(0, nl)) + (b < 0 ? "" : " | " + text.substring(b + 4));
        } catch (Throwable e) {
            return "error: " + e;
        }
    }

    private static byte[] readAll(java.io.InputStream in) throws java.io.IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
        return out.toByteArray();
    }

    /** A file from res/raw as text. */
    private static String raw(String name) {
        try { return new String(java.nio.file.Files.readAllBytes(new java.io.File(System.getProperty("src", "src/com/home/tvlauncher"), "../../../../res/raw/" + name).toPath()), java.nio.charset.StandardCharsets.UTF_8); }
        catch (java.io.IOException e) { return ""; }
    }

    /** The source of one method, from its signature to its closing brace ("" if not found). */
    private static String body(String src, String sig) {
        int i = src.indexOf(sig);
        if (i < 0) return "";
        int depth = 0;
        for (int j = src.indexOf('{', i); j >= 0 && j < src.length(); j++) {
            char c = src.charAt(j);
            if (c == '{') depth++;
            else if (c == '}' && --depth == 0) return src.substring(i, j + 1);
        }
        return "";
    }

    private static int count(String s, String part) {
        int n = 0;
        for (int i = s.indexOf(part); i >= 0; i = s.indexOf(part, i + part.length())) n++;
        return n;
    }

    /** The notes card's box on the grid at its tallest: {left, top, right, bottom}. */
    static int[] cardBox(String look) {
        int[] at = CardLooks.place(look);
        int w = at[1], h = CardLooks.budget(look), g = at[0];
        int hg = g & android.view.Gravity.RELATIVE_HORIZONTAL_GRAVITY_MASK;
        int left = hg == android.view.Gravity.END ? 1920 - at[3] - w : hg == android.view.Gravity.CENTER_HORIZONTAL ? (1920 - w) / 2 : at[3];
        int top = (g & android.view.Gravity.VERTICAL_GRAVITY_MASK) == android.view.Gravity.BOTTOM ? 1080 - at[2] - h : at[2];
        return new int[]{left, top, left + w, top + h};
    }

    static boolean overlap(int[] p, int[] q) { return p[0] < q[2] && q[0] < p[2] && p[1] < q[3] && q[1] < p[3]; }

    /** 1.2.8: the chosen look kept after a failure, the poster peer check, the helper only at start, the link's handler. */
    private static void patch128() {
        // a failed look: Glass for now, the chosen look kept and tried again later
        eq("look: the chosen look is built", "appletv", HomeActivity.lookToBuild("appletv", null));
        eq("look: Glass while the chosen look has failed", "glass", HomeActivity.lookToBuild("appletv", "appletv"));
        eq("look: another look picked is built", "spotlight", HomeActivity.lookToBuild("spotlight", "appletv"));
        eq("look: nothing chosen means Glass", "glass", HomeActivity.lookToBuild(null, null));
        // posters: the address really connected to is checked
        eq("posters: a home address is refused", "refused", peer("192.168.0.20"));
        eq("posters: loopback is refused", "refused", peer("127.0.0.1"));
        eq("posters: a mapped home address is refused", "refused", peer("::ffff:10.0.0.1"));
        eq("posters: a public address passes", "ok", peer("93.184.216.34"));
        eq("posters: no address is refused", "refused", peer(null));
        eq("posters: a connected socket to a home address is closed before TLS", "refused, closed", wrapLoopback());
        // the Home button helper: put back only when the TV (or the app) has just started
        eq("helper: put back at start", true, Lock.mayTurnOn(false, true, false, true));
        eq("helper: not on a Home visit or the 15-minute check", false, Lock.mayTurnOn(false, false, false, true));
        eq("helper: not when the person switched it off", false, Lock.mayTurnOn(false, true, true, true));
        eq("helper: not without the permission", false, Lock.mayTurnOn(false, true, false, false));
        eq("helper: nothing to do when on", false, Lock.mayTurnOn(true, true, false, true));
        // the phone link's accept loop: errors from a stopped or replaced socket are not logged
        eq("link: listening while running and open", true, NotesLink.listening(true, false));
        eq("link: a closed socket is a stopped or replaced link", false, NotesLink.listening(true, true));
        eq("link: stopped", false, NotesLink.listening(false, false));
        // the handler itself: the head's clock is the accept time it is given
        eq("link handler: a silent phone accepted 2.5 s ago is let go at once", "let go quickly, no answer",
                linkHandle(null, true, false, null, 2500));
        eq("link handler: a silent phone accepted just now gets its 2 s", true,
                linkHandle(null, true, false, null, 0).startsWith("let go after"));
        // a request whose opening has ended changes nothing and gets no answer
        eq("link handler: an ended opening answers nothing", "returned quickly, no answer",
                linkHandle("GET /api/notes HTTP/1.1\r\nHost: elsewhere\r\nX-Code: 123456\r\n\r\n", false, false, null, 0));
        eq("link handler: an open one answers (wrong host here)", "returned quickly, answered",
                linkHandle("GET /api/notes HTTP/1.1\r\nHost: elsewhere\r\nX-Code: 123456\r\n\r\n", true, false, null, 0));
        eq("link handler: stopped while the body came in: nothing changed", "returned quickly, no answer",
                linkHandle("POST /api/notes HTTP/1.1\r\nHost: tv:8790\r\nX-Code: 123456\r\nContent-Length: 2\r\n\r\n", true, true, "{}", 0));
        // Wireless debugging: turned back on for 7 days after setup asked for it
        long day = 24L * 60 * 60 * 1000;
        eq("wifi adb: the time setup recorded", 5000L, Lock.keepUntil(5000, 1));
        eq("wifi adb: an older setup gets 7 days from when it was first noticed", 1000 + 7 * day, Lock.keepUntil(0, 1000));
        long t0 = Lock.CLOCK_SANE;
        eq("wifi adb: on within the 7 days", true, Lock.keepNow(true, t0 + 10 * day, t0 + 9 * day));
        eq("wifi adb: off after them", false, Lock.keepNow(true, t0 + 10 * day, t0 + 10 * day));
        eq("wifi adb: never when not asked", false, Lock.keepNow(false, t0 + 10 * day, t0 + 1));
        eq("wifi adb: not while the clock isn't set yet", false, Lock.keepNow(true, t0 + 10 * day, 86_400_000L));
        // push: an optional access token, sent only as a Bearer header over https
        String[] ps = PushFeed.clean("https://ntfy.example.org/", "family-topic-123", "tk_abcdefghijklmnop");
        eq("push: server kept without the slash", "https://ntfy.example.org", ps[0]);
        eq("push: token kept", "tk_abcdefghijklmnop", ps[2]);
        eq("push: plain http server replaced", PushFeed.DEFAULT_SERVER, PushFeed.clean("http://x.org", "family-topic-123", null)[0]);
        eq("push: no token is empty", "", PushFeed.clean(null, "family-topic-123", null)[2]);
        eq("push: a bad token is dropped", "", PushFeed.clean(null, "family-topic-123", "tk bad\nheader")[2]);
        eq("push: short topic means off", true, PushFeed.clean(null, "short", "tk_abcdefghijklmnop") == null);
        eq("push: header with a token", "Bearer tk_abcdefghijklmnop", PushFeed.auth("tk_abcdefghijklmnop"));
        eq("push: no header without one", null, PushFeed.auth(""));
        // a restore whose undo also fails
        restoreUndoFails();
    }

    static String peer(String literal) {
        try {
            Posters.checkPeer(literal == null ? null : java.net.InetAddress.getByName(literal));
            return "ok";
        } catch (java.io.IOException e) {
            return "refused";
        } catch (Exception e) {
            return e.toString();
        }
    }

    /** The wrapped socket maker, handed a socket connected to loopback: refused, and that socket closed. */
    static String wrapLoopback() {
        try (java.net.ServerSocket s = new java.net.ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress());
             java.net.Socket raw = new java.net.Socket(java.net.InetAddress.getLoopbackAddress(), s.getLocalPort())) {
            Posters.PublicOnly f = new Posters.PublicOnly((javax.net.ssl.SSLSocketFactory) javax.net.ssl.SSLSocketFactory.getDefault());
            try {
                f.createSocket(raw, "example.com", 443, true);
                return "let through";
            } catch (java.io.IOException e) {
                return "refused, " + (raw.isClosed() ? "closed" : "left open");
            }
        } catch (Exception e) {
            return e.toString();
        }
    }

    /** The undo of one replaced file fails too: the failure is passed on with the undo's attached, the rest go back. */
    static void restoreUndoFails() {
        java.io.File d = null;
        try {
            d = java.nio.file.Files.createTempDirectory("undo").toFile();
            java.io.File a = new java.io.File(d, "a"), b = new java.io.File(d, "b"), c = new java.io.File(d, "c");
            write(a, "old a"); write(b, "old b");
            java.io.File sa = new java.io.File(d, "a.restore"), sb = new java.io.File(d, "b.restore"), sc = new java.io.File(d, "c.restore");
            write(sa, "new a"); write(sb, "new b"); // c's staged file is missing: the third move fails
            java.io.File blocker = new java.io.File(d, "a.undo"); // a folder (not empty) where a's undo copy must go
            blocker.mkdir();
            write(new java.io.File(blocker, "x"), "x");
            String threw = "nothing";
            int attached = -1;
            try { Backup.swapAll(new java.io.File[]{sa, sb, sc}, new java.io.File[]{a, b, c}); }
            catch (Exception e) { threw = "threw"; attached = e.getSuppressed().length; }
            eq("undo fails: the restore failure is passed on", "threw", threw);
            eq("undo fails: the undo's failure is attached", 1, attached);
            eq("undo fails: the other file is back to old", "old b", text(b));
            eq("undo fails: the one that couldn't go back keeps the new content", "new a", text(a));
            eq("undo fails: c not created", false, c.exists());
            eq("undo fails: nothing staged left", 0, d.list((x, n) -> n.endsWith(".restore")).length);
            new java.io.File(blocker, "x").delete();
            blocker.delete();
        } catch (Exception e) {
            eq("undo fails: checks ran", "ran", e.toString());
        } finally {
            if (d != null) { java.io.File[] all = d.listFiles(); if (all != null) for (java.io.File f : all) f.delete(); d.delete(); }
        }
    }

    /** 1.2.7: the phone link's openings, its clock from accept, one row listener, and the rest timing. */
    private static void patch127() {
        // each opening of the link is its own: an old request can't stop a newer link
        NotesLink.Opening first = new NotesLink.Opening("111111", "x"), second = new NotesLink.Opening("222222", "x");
        eq("link: a request stops its own opening", true, NotesLink.owns(first, first));
        eq("link: an old request can't stop a newer link", false, NotesLink.owns(second, first));
        eq("link: nothing to stop when the link is off", false, NotesLink.owns(null, first));
        first.open = false;
        eq("link: a stopped opening stops nothing", false, NotesLink.owns(first, first));
        first.wrong.set(4);
        eq("link: a new opening starts its own count", 0, second.wrong.get());
        // the clock counts from accept; what already arrived is still read
        eq("link: a queued phone that sent its request is served", "read: GET /api/notes HTTP/1.1", queuedHead(true));
        eq("link: a queued silent connection is let go at once", "let go at once", queuedHead(false));
        eq("link: reads with time left", true, NotesLink.Deadline.mayRead(1, 0));
        eq("link: reads what arrived after the time", true, NotesLink.Deadline.mayRead(0, 3));
        eq("link: never waits after the time", false, NotesLink.Deadline.mayRead(0, 0));
        eq("posters: still stop at the time limit", -2, deadlineRead(System.currentTimeMillis() - 1));
        // one row listener: off the old row, onto the new one once, never twice
        Fake a = new Fake(), b = new Fake();
        java.util.function.Consumer<Fake> off = f -> f.listeners = Math.max(0, f.listeners - 1), on = f -> f.listeners++;
        WholeTiles.moveListener(null, a, off, on);
        WholeTiles.moveListener(a, b, off, on);
        eq("rows: the replaced row keeps no listener", 0, a.listeners);
        eq("rows: the new row has one", 1, b.listeners);
        WholeTiles.moveListener(b, a, off, on);
        WholeTiles.moveListener(a, a, off, on);
        eq("rows: a returning row has exactly one", 1, a.listeners);
        eq("rows: the row left behind has none", 0, b.listeners);
        // the rest timer: wakes when the 2 minutes are up, not when nothing moves
        long rest = V2.AmbientRoot.REST_AFTER_MS;
        eq("drift: rests 2 minutes after a key", rest, V2.AmbientRoot.restIn(true, true, 0));
        eq("drift: rests at the right time later on", 30_000L, V2.AmbientRoot.restIn(true, true, rest - 30_000));
        eq("drift: no wake-up while resting", -1L, V2.AmbientRoot.restIn(false, true, 0));
        eq("drift: no wake-up without animations", -1L, V2.AmbientRoot.restIn(true, false, 0));
    }

    /** 1.2.6: silent phone-link connections let go after 2 s; the Apple TV drift rests when nobody uses the TV. */
    private static void patch126() {
        // the phone link: a silent connection lets go of its worker after about 2 s; a quick request loses nothing
        eq("link: a silent phone is let go after about 2 s", "let go after about 2 s", silentHead());
        eq("link: the body is still there after the head", "POST /api/notes HTTP/1.1 | BODY", headThenBody());
        // Apple TV drift: runs only on screen, with motion on, and within 2 minutes of the last key
        long rest = V2.AmbientRoot.REST_AFTER_MS;
        eq("drift: runs right after a key", true, V2.AmbientRoot.moves(true, true, 0));
        eq("drift: still runs just before the rest", true, V2.AmbientRoot.moves(true, true, rest - 1));
        eq("drift: rests after 2 minutes without a key", false, V2.AmbientRoot.moves(true, true, rest));
        eq("drift: rest is 2 minutes", 120000L, rest);
        eq("drift: not while covered", false, V2.AmbientRoot.moves(false, true, 0));
        eq("drift: not with animations off", false, V2.AmbientRoot.moves(true, false, 0));
    }

    /** 1.2.5: phones served side by side, wallpaper requests, memory warnings, the logo cap. */
    private static void patch125() {
        // wrong codes counted exactly when phones send them at the same moment
        java.util.concurrent.atomic.AtomicInteger w = new java.util.concurrent.atomic.AtomicInteger();
        Thread[] ts = new Thread[8];
        for (int i = 0; i < ts.length; i++) {
            ts[i] = new Thread(() -> { for (int k = 0; k < 20000; k++) NotesLink.count(w, false); });
            ts[i].start();
        }
        for (Thread t : ts) { try { t.join(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } }
        eq("link: parallel wrong codes all counted", 160000, w.get());
        eq("link: a right code adds nothing", 160000, NotesLink.count(w, true));

        // the pool: 3 phones at once, 6 waiting, the next one turned away
        java.util.concurrent.ThreadPoolExecutor pool = NotesLink.newPool();
        java.util.concurrent.CountDownLatch hold = new java.util.concurrent.CountDownLatch(1);
        int taken = 0;
        String refused = "nothing refused";
        try {
            for (int i = 0; i < NotesLink.WORKERS + NotesLink.WAITING + 1; i++) {
                pool.execute(() -> { try { hold.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } });
                taken++;
            }
        } catch (java.util.concurrent.RejectedExecutionException full) {
            refused = "refused";
        } finally {
            hold.countDown();
            pool.shutdown();
        }
        eq("link: 3 served and 6 waiting are taken", NotesLink.WORKERS + NotesLink.WAITING, taken);
        eq("link: one more is turned away", "refused", refused);
        eq("link: serves 3 at once", 3, NotesLink.WORKERS);

        // wallpaper: only the newest request is shown
        eq("wallpaper: newest request shown", true, HomeActivity.stillWanted(4, 4));
        eq("wallpaper: older request dropped", false, HomeActivity.stillWanted(3, 4));
        eq("wallpaper: due at the tick after a background decode", true, HomeActivity.wallpaperDue(59_700, 1));
        eq("wallpaper: 15 minutes, due at the tick", true, HomeActivity.wallpaperDue(15 * 60_000L - 400, 15));
        eq("wallpaper: not due half way", false, HomeActivity.wallpaperDue(30_000, 1));
        eq("wallpaper: not due well before the time", false, HomeActivity.wallpaperDue(50_000, 1));

        // memory warnings
        eq("trim: running low", true, HomeActivity.trims(10));
        eq("trim: critical", true, HomeActivity.trims(15));
        eq("trim: not just because an app opened", false, HomeActivity.trims(20));
        eq("trim: in the background", true, HomeActivity.trims(40));
        eq("trim: complete", true, HomeActivity.trims(80));
        eq("trim: moderate running is left alone", false, HomeActivity.trims(5));

        // logos: at most MAX_LOGOS kept, least recently used goes first
        Logos.clear();
        for (int i = 0; i < Logos.MAX_LOGOS; i++) Logos.remember("app" + i, null);
        Logos.known("app0"); // used just now: stays
        Logos.remember("one more", null);
        eq("logos: the newest is kept", true, Logos.known("one more"));
        eq("logos: one used lately is kept", true, Logos.known("app0"));
        eq("logos: the least recently used went", false, Logos.known("app1"));
        Logos.clear();
    }

    /** 1.2.4: the restore swap rolls back, the failed-poster list is capped, and failures are logged once. */
    private static void patch124() {
        // swap: all three go in
        java.io.File d = null;
        try {
            d = java.nio.file.Files.createTempDirectory("swap").toFile();
            java.io.File a = new java.io.File(d, "a"), b = new java.io.File(d, "b"), c = new java.io.File(d, "c");
            write(a, "old a"); write(b, "old b"); // c didn't exist before
            java.io.File sa = new java.io.File(d, "a.restore"), sb = new java.io.File(d, "b.restore"), sc = new java.io.File(d, "c.restore");
            write(sa, "new a"); write(sb, "new b"); write(sc, "new c");
            Backup.swapAll(new java.io.File[]{sa, sb, sc}, new java.io.File[]{a, b, c});
            eq("swap: a new", "new a", text(a));
            eq("swap: b new", "new b", text(b));
            eq("swap: c new", "new c", text(c));
            eq("swap: nothing staged left", 0, d.list((x, n) -> n.endsWith(".restore")).length);

            // the third staged file is missing: the move fails, the first two go back, the new c goes away
            c.delete();
            write(a, "old a"); write(b, "old b");
            write(sa, "new a"); write(sb, "new b");
            String threw = "nothing";
            try { Backup.swapAll(new java.io.File[]{sa, sb, sc}, new java.io.File[]{a, b, c}); }
            catch (Exception e) { threw = "threw"; }
            eq("swap fails: the failure is passed on", "threw", threw);
            eq("swap fails: a back to old", "old a", text(a));
            eq("swap fails: b back to old", "old b", text(b));
            eq("swap fails: c still absent", false, c.exists());
            eq("swap fails: no undo files left", 0, d.list((x, n) -> n.endsWith(".undo")).length);

            // the second move fails and the first target didn't exist before: it is removed again
            a.delete();
            write(sa, "new a"); sb.delete(); write(sc, "new c");
            threw = "nothing";
            try { Backup.swapAll(new java.io.File[]{sa, sb, sc}, new java.io.File[]{a, b, c}); }
            catch (Exception e) { threw = "threw"; }
            eq("swap fails early: passed on", "threw", threw);
            eq("swap fails early: new a removed", false, a.exists());
            eq("swap fails early: b untouched", "old b", text(b));
            eq("swap fails early: staged c deleted", false, sc.exists());
        } catch (Exception e) {
            eq("swap checks ran", "ran", e.toString());
        } finally {
            if (d != null) { java.io.File[] all = d.listFiles(); if (all != null) for (java.io.File f : all) f.delete(); d.delete(); }
        }

        // failed posters: capped; a full list forgets only its oldest (1.2.8)
        java.util.Set<String> failedSet = java.util.Collections.synchronizedSet(new java.util.LinkedHashSet<>());
        for (int i = 0; i < Posters.MAX_FAILED; i++) Posters.markFailed(failedSet, "u" + i);
        eq("failed posters: full list kept", Posters.MAX_FAILED, failedSet.size());
        Posters.markFailed(failedSet, "next");
        eq("failed posters: still full, not emptied", Posters.MAX_FAILED, failedSet.size());
        eq("failed posters: the new one is in", true, failedSet.contains("next"));
        eq("failed posters: the oldest is forgotten", false, failedSet.contains("u0"));
        eq("failed posters: the next oldest is kept", true, failedSet.contains("u1"));
        Posters.markFailed(failedSet, "next");
        eq("failed posters: same one twice counts once", Posters.MAX_FAILED, failedSet.size());
        Posters.markFailed(failedSet, "u1"); // failed again: now the newest, so u2 goes next
        Posters.markFailed(failedSet, "later");
        eq("failed posters: a repeated one becomes the newest", true, failedSet.contains("u1"));
        eq("failed posters: then the oldest after it goes", false, failedSet.contains("u2"));

        // failures logged once per place
        java.util.Set<String> seen = new java.util.HashSet<>();
        eq("oops: first time logged", true, Oops.first(seen, "x"));
        eq("oops: second time quiet", false, Oops.first(seen, "x"));
        eq("oops: another place logged", true, Oops.first(seen, "y"));
        for (int i = 0; i < Oops.MAX_PLACES; i++) Oops.first(seen, "p" + i);
        eq("oops: at most MAX_PLACES remembered", Oops.MAX_PLACES, seen.size());
        eq("oops: past the cap, quiet", false, Oops.first(seen, "late"));
    }

    private static void write(java.io.File f, String t) throws java.io.IOException {
        java.nio.file.Files.write(f.toPath(), t.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private static String text(java.io.File f) {
        try { return new String(java.nio.file.Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8); }
        catch (java.io.IOException e) { return "(unreadable)"; }
    }

    /** 1.2.3: the family's files kept private on Android 9 and 10, and the ADB-only export. */
    private static void privateStorage() {
        eq("Android 9 private", true, Private.used(28));
        eq("Android 10 private", true, Private.used(29));
        eq("Android 11 shared folder as before", false, Private.used(30));
        eq("Android 14 shared folder as before", false, Private.used(34));
        eq("nothing shared: keep", "keep", Private.plan(false, false));
        eq("nothing shared, private there: keep", "keep", Private.plan(false, true));
        eq("shared only: move (first time, or pushed back after a reinstall)", "move", Private.plan(true, false));
        eq("both: private wins", "drop", Private.plan(true, true));
        eq("no push link in config: keep", "keep", Private.pushPlan(false, false, false));
        eq("push link, first time: move", "move", Private.pushPlan(false, true, false));
        eq("push link, private one there: drop", "drop", Private.pushPlan(false, true, true));
        eq("push link turning up after the move: drop", "drop", Private.pushPlan(true, true, false));
        eq("export: notes", "notes.json", ExportProvider.allowed("/notes.json"));
        eq("export: to-dos", "todo.json", ExportProvider.allowed("todo.json"));
        eq("export: not config", null, ExportProvider.allowed("/config.json"));
        eq("export: not the push link", null, ExportProvider.allowed("/push.json"));
        eq("export: no paths", null, ExportProvider.allowed("/../notes.json"));
        eq("export: no sub-folders", null, ExportProvider.allowed("/x/notes.json"));
        eq("export: no name", null, ExportProvider.allowed("/"));
        eq("export: nothing", null, ExportProvider.allowed(null));
    }

    /** 1.2.3: the push feed reads lines with a size limit instead of BufferedReader.readLine. */
    private static void pushLines() {
        try {
            java.io.Reader r = new java.io.BufferedReader(new java.io.StringReader("ab\ncd\r\nef\rgh"));
            eq("line 1", "ab", Lines.read(r, 10));
            eq("CRLF line", "cd", Lines.read(r, 10));
            eq("CR line", "ef", Lines.read(r, 10));
            eq("last line without break", "gh", Lines.read(r, 10));
            eq("end", null, Lines.read(r, 10));
            StringBuilder big = new StringBuilder();
            for (int i = 0; i < 50; i++) big.append('x');
            r = new java.io.BufferedReader(new java.io.StringReader(big + "\nok\n\n"));
            eq("long line marked", true, Lines.read(r, 20) == Lines.TOO_LONG);
            eq("next line still read after a long one", "ok", Lines.read(r, 20));
            eq("empty line is not the end", "", Lines.read(r, 20));
            eq("then the end", null, Lines.read(r, 20));
            eq("exactly the limit is kept", "xxxxx", Lines.read(new java.io.BufferedReader(new java.io.StringReader("xxxxx")), 5));
            eq("one over the limit is too long", true, Lines.read(new java.io.BufferedReader(new java.io.StringReader("xxxxxx")), 5) == Lines.TOO_LONG);
            // an endless stream with no line break: the reader must finish it without keeping it
            java.io.Reader endless = new java.io.Reader() {
                int left = 5_000_000;
                public int read(char[] c, int o, int n) { if (left <= 0) return -1; int k = Math.min(n, left); java.util.Arrays.fill(c, o, o + k, 'y'); left -= k; return k; }
                public void close() { }
            };
            eq("5 MB without a line break is thrown away", true, Lines.read(new java.io.BufferedReader(endless), 16 * 1024) == Lines.TOO_LONG);
        } catch (java.io.IOException e) {
            eq("push lines threw", null, e.toString());
        }
    }
}
