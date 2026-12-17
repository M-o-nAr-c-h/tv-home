package com.home.tvlauncher;

import java.io.IOException;
import java.io.Reader;

/** Size-limited line reading for network streams (no Android classes, so the plain-JVM tests can use it). */
final class Lines {
    private Lines() { }

    /** Marks a line longer than the limit (compare with ==): it was read and thrown away, not kept in memory. */
    static final String TOO_LONG = new String("(too long)");

    /**
     * One line without its line break (\n, \r\n or \r), or null at the end. A line longer than {@code max} chars is
     * read to its end without being stored and comes back as {@link #TOO_LONG}, so a server that never sends a line
     * break can't fill the memory (BufferedReader.readLine would keep growing).
     */
    static String read(Reader in, int max) throws IOException {
        StringBuilder b = new StringBuilder();
        boolean over = false, any = false;
        for (int ch; (ch = in.read()) != -1; ) {
            any = true;
            if (ch == '\n') break;
            if (ch == '\r') { in.mark(1); if (in.read() != '\n') in.reset(); break; }
            if (over) continue;
            if (b.length() >= max) { over = true; b.setLength(0); b.trimToSize(); continue; }
            b.append((char) ch);
        }
        if (!any) return null;
        return over ? TOO_LONG : b.toString();
    }
}
