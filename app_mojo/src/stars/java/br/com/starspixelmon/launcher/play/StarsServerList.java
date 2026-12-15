package br.com.starspixelmon.launcher.play;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Locale;

/**
 * Keeps the Stars server in the game's server list (servers.dat).
 *
 * Pixelmon fills an empty server list with its own partner servers, so if a player deletes the
 * Stars server, it would be gone for good. On JOGAR, Stars puts its entry back at the top when
 * it's missing; every other server in the list is kept as it is.
 *
 * servers.dat is uncompressed NBT: a compound holding a "servers" list of compounds (name, ip,
 * ...). Only that list is changed; the rest of the file is copied byte for byte.
 */
public final class StarsServerList {
    private StarsServerList() {}

    /** Where the "servers" list's entries are in the file. */
    private static final class ListSpan {
        int countPos;   // the list's int32 entry count
        int firstEntry; // first byte of the first entry
        int end;        // first byte after the last entry
        int count;
    }

    /**
     * Makes sure target lists the server of the pack's default file. A missing target gets a
     * copy of the default. A file that can't be read is left alone.
     */
    static void ensureServer(File target, File defaults) throws IOException {
        byte[] def = Files.readAllBytes(defaults.toPath());
        if (!target.isFile()) {
            write(target, def);
            return;
        }
        byte[] cur = Files.readAllBytes(target.toPath());
        ListSpan defList = findServers(def);
        ListSpan curList = findServers(cur);
        if (defList == null || defList.count == 0) return;
        if (curList == null) return; // not a file we understand: don't touch it

        // The Stars entry: the first one of the default file.
        int entryEnd = skipCompoundBody(ByteBuffer.wrap(def), defList.firstEntry);
        byte[] entry = new byte[entryEnd - defList.firstEntry];
        System.arraycopy(def, defList.firstEntry, entry, 0, entry.length);
        String ip = ipOf(entry);
        if (ip == null) return;
        if (listHasIp(cur, curList, ip)) return;

        ByteArrayOutputStream out = new ByteArrayOutputStream(cur.length + entry.length);
        out.write(cur, 0, curList.countPos);
        out.write(ByteBuffer.allocate(4).putInt(curList.count + 1).array(), 0, 4);
        out.write(entry, 0, entry.length);                                    // Stars first
        out.write(cur, curList.firstEntry, cur.length - curList.firstEntry);  // then the rest
        write(target, out.toByteArray());
    }

    private static void write(File target, byte[] data) throws IOException {
        File parent = target.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) throw new IOException("mkdirs " + parent);
        File tmp = new File(target.getPath() + ".stars-tmp");
        Files.write(tmp.toPath(), data);
        if (target.exists() && !target.delete()) throw new IOException("delete " + target);
        if (!tmp.renameTo(target)) throw new IOException("rename " + tmp);
    }

    // ---- Reading NBT ----------------------------------------------------------------------------

    /** The root compound's "servers" list of compounds, or null if the file isn't like that. */
    private static ListSpan findServers(byte[] data) {
        try {
            ByteBuffer b = ByteBuffer.wrap(data);
            if (b.get() != 10) return null;          // root is a compound
            skip(b, b.getShort() & 0xFFFF); // root name
            while (true) {
                byte type = b.get();
                if (type == 0) return null;          // end: no "servers" list
                String name = readString(b);
                if (type == 9 && name.equals("servers")) {
                    byte elem = b.get();
                    ListSpan s = new ListSpan();
                    s.countPos = b.position();
                    s.count = b.getInt();
                    s.firstEntry = b.position();
                    if (s.count > 0 && elem != 10) return null;
                    int pos = s.firstEntry;
                    for (int i = 0; i < s.count; i++) pos = skipCompoundBody(b, pos);
                    s.end = pos;
                    return s;
                }
                skipPayload(b, type);
            }
        } catch (RuntimeException e) {
            return null; // truncated or odd file
        }
    }

    /** Skips a compound's tags from pos; returns the position after its end tag. */
    private static int skipCompoundBody(ByteBuffer b, int pos) {
        b.position(pos);
        while (true) {
            byte type = b.get();
            if (type == 0) return b.position();
            skip(b, b.getShort() & 0xFFFF); // tag name
            skipPayload(b, type);
        }
    }

    private static void skipPayload(ByteBuffer b, byte type) {
        switch (type) {
            case 1: skip(b, 1); break;
            case 2: skip(b, 2); break;
            case 3: case 5: skip(b, 4); break;
            case 4: case 6: skip(b, 8); break;
            case 7: skip(b, b.getInt()); break;
            case 8: skip(b, b.getShort() & 0xFFFF); break;
            case 9: {
                byte elem = b.get();
                int n = b.getInt();
                for (int i = 0; i < n; i++) {
                    if (elem == 10) skipCompoundBody(b, b.position());
                    else skipPayload(b, elem);
                }
                break;
            }
            case 10: skipCompoundBody(b, b.position()); break;
            case 11: skip(b, 4 * b.getInt()); break;
            case 12: skip(b, 8 * b.getInt()); break;
            default: throw new IllegalStateException("NBT tag " + type);
        }
    }

    /**
     * Moves past n bytes. Read the length first: in b.position(b.position() + b.getShort())
     * the position is taken before the length is read, landing 2 bytes short.
     */
    private static void skip(ByteBuffer b, int n) {
        if (n < 0) throw new IllegalStateException("negative length");
        b.position(b.position() + n);
    }

    private static String readString(ByteBuffer b) {
        int len = b.getShort() & 0xFFFF;
        String s = new String(b.array(), b.position(), len, StandardCharsets.UTF_8);
        b.position(b.position() + len);
        return s;
    }

    /** The "ip" string of one entry (its compound body). */
    private static String ipOf(byte[] entry) {
        ByteBuffer b = ByteBuffer.wrap(entry);
        while (b.hasRemaining()) {
            byte type = b.get();
            if (type == 0) return null;
            String name = readString(b);
            if (type == 8 && name.equals("ip")) return readString(b);
            skipPayload(b, type);
        }
        return null;
    }

    private static boolean listHasIp(byte[] data, ListSpan list, String ip) {
        String want = normalize(ip);
        ByteBuffer b = ByteBuffer.wrap(data);
        int pos = list.firstEntry;
        for (int i = 0; i < list.count; i++) {
            int end = skipCompoundBody(b, pos);
            byte[] entry = new byte[end - pos];
            System.arraycopy(data, pos, entry, 0, entry.length);
            String other = ipOf(entry);
            if (other != null && normalize(other).equals(want)) return true;
            pos = end;
        }
        return false;
    }

    /** "Jogar.StarsPixelmon.com.br:25565" and "jogar.starspixelmon.com.br" are the same server. */
    private static String normalize(String ip) {
        String s = ip.trim().toLowerCase(Locale.ROOT);
        if (s.endsWith(":25565")) s = s.substring(0, s.length() - 6);
        return s;
    }
}
