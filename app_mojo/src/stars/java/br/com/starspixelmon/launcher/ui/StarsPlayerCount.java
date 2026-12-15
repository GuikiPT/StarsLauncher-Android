package br.com.starspixelmon.launcher.ui;

import br.com.starspixelmon.launcher.core.StarsConfig;

import android.content.Context;
import android.util.AttributeSet;

import androidx.appcompat.widget.AppCompatTextView;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

import git.artdeell.mojo.R;

/**
 * Players online on the Stars server, or "OFFLINE", checked every minute while on screen.
 * Uses the same legacy server list ping (0xFE 0x01) as the desktop launcher.
 */
public class StarsPlayerCount extends AppCompatTextView {
    private static final long INTERVAL_MS = 60 * 1000;
    private boolean mRunning;
    private int mRound;
    private final Runnable mLoop = new Runnable() {
        @Override
        public void run() {
            ping();
            StarsConfig.MAIN.postDelayed(this, INTERVAL_MS);
        }
    };

    public StarsPlayerCount(Context context) {
        this(context, null);
    }

    public StarsPlayerCount(Context context, AttributeSet attrs) {
        super(context, attrs);
        setText("–");
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        setRunning(visibility == VISIBLE && isAttachedToWindow());
    }

    @Override
    protected void onDetachedFromWindow() {
        setRunning(false);
        super.onDetachedFromWindow();
    }

    private void setRunning(boolean running) {
        if (running == mRunning) return;
        mRunning = running;
        StarsConfig.MAIN.removeCallbacks(mLoop);
        mRound++;
        if (running) mLoop.run();
    }

    private void ping() {
        final int round = mRound;
        StarsConfig.EXECUTOR.execute(() -> {
            String players;
            try {
                players = String.valueOf(onlinePlayers(StarsConfig.SERVER_HOST, StarsConfig.SERVER_PORT));
            } catch (Exception e) {
                players = null;
            }
            final String text = players;
            StarsConfig.MAIN.post(() -> {
                if (round != mRound) return;
                setText(text != null ? text : getContext().getString(R.string.stars_players_offline));
            });
        });
    }

    static int onlinePlayers(String host, int port) throws IOException {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), 5000);
            socket.setSoTimeout(5000);
            OutputStream out = socket.getOutputStream();
            out.write(new byte[]{(byte) 0xFE, 0x01});
            out.flush();
            DataInputStream in = new DataInputStream(socket.getInputStream());
            if (in.readUnsignedByte() != 0xFF) throw new IOException("Not a server list reply");
            int length = in.readUnsignedShort();
            if (length <= 0 || length > 4096) throw new IOException("Bad reply length");
            byte[] chars = new byte[length * 2];
            in.readFully(chars);
            String reply = new String(chars, StandardCharsets.UTF_16BE);
            // 1.4+: "§1\0protocol\0version\0motd\0online\0max". Older: "motd§online§max".
            String[] parts = reply.startsWith("§1") ? reply.split("\u0000") : null;
            if (parts != null && parts.length >= 6) return Integer.parseInt(parts[4].trim());
            String[] old = reply.split("§");
            if (old.length >= 3) return Integer.parseInt(old[old.length - 2].trim());
            throw new IOException("Unknown reply");
        }
    }
}
