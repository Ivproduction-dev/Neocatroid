package org.catrobat.catroid.io;

import android.graphics.Bitmap;
import android.util.LruCache;

import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

public final class ThumbnailCache {
	private static final int MAX_BYTES = (int) Math.min(16L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 32);
	public static final ThumbnailCache SHARED = new ThumbnailCache(MAX_BYTES);

	private static final class Entry {
		final Bitmap bitmap;
		final int bytes;

		Entry(Bitmap bitmap) {
			this.bitmap = bitmap;
			bytes = bitmap.getAllocationByteCount();
		}
	}

	private final LruCache<String, Entry> thumbnails;
	private final ConcurrentHashMap<String, Bitmap> loading = new ConcurrentHashMap<>();

	public ThumbnailCache(int maxBytes) {
		thumbnails = new LruCache<String, Entry>(maxBytes) {
			@Override
			protected int sizeOf(String key, Entry entry) {
				return entry.bytes;
			}
		};
	}

	public Bitmap get(String key) {
		Entry entry = thumbnails.get(key);
		return entry == null || entry.bitmap.isRecycled() ? null : entry.bitmap;
	}

	public void remove(String key) {
		// A view may still own the bitmap after eviction.
		thumbnails.remove(key);
	}

	public Bitmap load(String key, Supplier<Bitmap> decode) {
		Bitmap cached = get(key);
		if (cached != null) return cached;
		Bitmap result = loading.computeIfAbsent(key, ignored -> {
			Bitmap existing = get(key);
			if (existing != null) return existing;
			Bitmap bitmap = decode.get();
			if (bitmap != null && !bitmap.isRecycled()) {
				Entry entry = new Entry(bitmap);
				if (entry.bytes > 0 && entry.bytes <= thumbnails.maxSize()) thumbnails.put(key, entry);
			}
			return bitmap;
		});
		if (result != null) loading.remove(key, result);
		return result;
	}
}
