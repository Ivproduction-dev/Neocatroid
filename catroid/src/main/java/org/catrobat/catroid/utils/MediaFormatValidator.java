package org.catrobat.catroid.utils;

import android.content.Context;
import android.graphics.BitmapFactory;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;

import java.io.InputStream;
import java.nio.ByteBuffer;

public final class MediaFormatValidator {

	private MediaFormatValidator() {
	}

	public static boolean isValidImage(Context context, Uri uri) {
		if (context == null || uri == null) {
			return false;
		}
		try (InputStream inputStream = context.getContentResolver().openInputStream(uri)) {
			if (inputStream == null) {
				return false;
			}
			BitmapFactory.Options options = new BitmapFactory.Options();
			options.inJustDecodeBounds = true;
			BitmapFactory.decodeStream(inputStream, null, options);
			return options.outWidth > 0 && options.outHeight > 0
					&& options.outMimeType != null
					&& options.outMimeType.startsWith("image/");
		} catch (Exception e) {
			return false;
		}
	}

	public static boolean isValidSound(Context context, Uri uri) {
		if (context == null || uri == null) {
			return false;
		}
		MediaExtractor extractor = new MediaExtractor();
		try {
			extractor.setDataSource(context, uri, null);
			for (int i = 0; i < extractor.getTrackCount(); i++) {
				MediaFormat format = extractor.getTrackFormat(i);
				String mime = format.getString(MediaFormat.KEY_MIME);
				if (mime != null && mime.startsWith("audio/")) {
					extractor.selectTrack(i);
					ByteBuffer buffer = ByteBuffer.allocate(8192);
					return extractor.readSampleData(buffer, 0) > 0;
				}
			}
			return false;
		} catch (Exception e) {
			return false;
		} finally {
			extractor.release();
		}
	}
}
