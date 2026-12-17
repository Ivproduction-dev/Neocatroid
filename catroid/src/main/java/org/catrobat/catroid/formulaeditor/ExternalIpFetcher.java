package org.catrobat.catroid.formulaeditor;

import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.atomic.AtomicBoolean;

public final class ExternalIpFetcher {

	private static final String TAG = ExternalIpFetcher.class.getSimpleName();
	private static final long CACHE_TTL_MILLIS = 10 * 60 * 1000L;
	private static final long FAILURE_TTL_MILLIS = 30 * 1000L;
	private static final int TIMEOUT_MILLIS = 5000;
	private static final int MAX_BODY_BYTES = 256;

	private static volatile String cachedIp = "Unknown";
	private static volatile long cachedAt = 0L;
	private static final AtomicBoolean refreshing = new AtomicBoolean(false);

	private ExternalIpFetcher() {
	}

	public static String getExternalIp() {
		String current = cachedIp;
		long now = System.currentTimeMillis();
		long ttl = "Unknown".equals(current) ? FAILURE_TTL_MILLIS : CACHE_TTL_MILLIS;
		if (now - cachedAt >= ttl && refreshing.compareAndSet(false, true)) {
			Thread thread = new Thread(new Runnable() {
				@Override
				public void run() {
					try {
						refresh();
					} finally {
						refreshing.set(false);
					}
				}
			}, "ExternalIpFetcher");
			thread.setDaemon(true);
			thread.start();
		}
		return current;
	}

	private static void refresh() {
		String result = "Unknown";
		HttpURLConnection connection = null;
		try {
			connection = (HttpURLConnection) new URL("https://api.ipify.org").openConnection();
			connection.setRequestMethod("GET");
			connection.setConnectTimeout(TIMEOUT_MILLIS);
			connection.setReadTimeout(TIMEOUT_MILLIS);
			int code = connection.getResponseCode();
			if (code == 200) {
				String body = readBody(connection.getInputStream());
				if (body != null && !body.trim().isEmpty()) {
					result = body.trim();
				}
			}
		} catch (Throwable e) {
			Log.e(TAG, "Failed to fetch external IP", e);
		} finally {
			if (connection != null) {
				try { connection.disconnect(); } catch (Throwable ignored) {}
			}
		}
		long now = System.currentTimeMillis();
		if ("Unknown".equals(result) && !"Unknown".equals(cachedIp)) {
			cachedAt = now - CACHE_TTL_MILLIS + FAILURE_TTL_MILLIS;
		} else {
			cachedIp = result;
			cachedAt = now;
		}
	}

	private static String readBody(InputStream input) throws Exception {
		try {
			ByteArrayOutputStream output = new ByteArrayOutputStream();
			byte[] buffer = new byte[128];
			while (true) {
				int read = input.read(buffer);
				if (read < 0) {
					break;
				}
				if (output.size() + read > MAX_BODY_BYTES) {
					return null;
				}
				output.write(buffer, 0, read);
			}
			return output.toString("UTF-8");
		} finally {
			try { input.close(); } catch (Throwable ignored) {}
		}
	}
}
