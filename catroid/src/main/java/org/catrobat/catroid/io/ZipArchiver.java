/*
 * Catroid: An on-device visual programming system for Android devices
 * Copyright (C) 2010-2022 The Catrobat Team
 * (<http://developer.catrobat.org/credits>)
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * An additional term exception under section 7 of the GNU Affero
 * General Public License, version 3, is available at
 * http://developer.catrobat.org/license_additional_term
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package org.catrobat.catroid.io;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.ArrayList;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

public class ZipArchiver {

	private static final String DIRECTORY_LEVEL_UP = "../";
	private static final int COPY_BUFFER = 128 * 1024;
	private static final int COMPRESSION_LEVEL = 6;

	private static final String[] ROOT_JUNK_FILES = {
			"undo_code.xml", "code_undo.xml", "tmp_code.xml", "automatic_screenshot.png",
			"devicevariables.json", "devicelists.json"
	};
	private static final String[] ANYWHERE_JUNK_SUFFIXES = {".tmp"};
	private static final String[] ANYWHERE_JUNK_NAMES = {".ds_store", "thumbs.db", "desktop.ini"};
	private static final String[] STORED_EXTENSIONS = {
			"jpg", "jpeg", "png", "webp", "mp3", "m4a", "aac", "ogg", "oga", "glb"
	};

	private static final long MAX_UNCOMPRESSED_SIZE = 3072L * 1024 * 1024;
	private static final long MAX_ENTRY_SIZE = 200L * 1024 * 1024;
	private static final int MAX_COMPRESSION_RATIO = 100;
	private static final int MAX_ENTRY_COUNT = 10000;

	public void zip(File archive, File[] files) throws IOException {
		archive.createNewFile();
		FileOutputStream fileOutputStream = new FileOutputStream(archive);
		ZipOutputStream zipOutputStream = new ZipOutputStream(fileOutputStream);
		try {
			zipOutputStream.setLevel(COMPRESSION_LEVEL);
			writeZipEntriesToStream(zipOutputStream, Arrays.asList(files), "");
		} finally {
			zipOutputStream.close();
			fileOutputStream.close();
		}
	}

	public void zipDedup(File archive, File[] files) throws IOException {
		zipDedupWithExtraEntry(archive, files, null, null);
	}

	// Как zipDedup, но в архив добавляется одна запись из памяти, которой
	// нет на диске, например author_signature.json. Файл с тем же именем в
	// корне проекта при этом в архив не кладётся, чтобы не было дублей.
	public void zipDedupWithExtraEntry(File archive, File[] files, String extraEntryName,
			byte[] extraEntryBytes) throws IOException {
		java.security.MessageDigest md5;
		try {
			md5 = java.security.MessageDigest.getInstance("MD5");
		} catch (java.security.NoSuchAlgorithmException e) {
			throw new IOException(e);
		}
		Map<String, String> seenHashes = new HashMap<>();
		List<String[]> duplicates = new ArrayList<>();

		archive.createNewFile();
		FileOutputStream fileOutputStream = new FileOutputStream(archive);
		ZipOutputStream zipOutputStream = new ZipOutputStream(fileOutputStream);
		try {
			zipOutputStream.setLevel(COMPRESSION_LEVEL);
			writeDedupEntriesToStream(zipOutputStream, Arrays.asList(files), "", md5, seenHashes, duplicates,
					extraEntryName);
			if (!duplicates.isEmpty()) {
				String manifest = buildDedupManifest(duplicates);
				zipOutputStream.putNextEntry(new ZipEntry("dedup_manifest.json"));
				zipOutputStream.write(manifest.getBytes(java.nio.charset.StandardCharsets.UTF_8));
				zipOutputStream.closeEntry();
			}
			if (extraEntryName != null && extraEntryBytes != null) {
				zipOutputStream.putNextEntry(new ZipEntry(extraEntryName));
				zipOutputStream.write(extraEntryBytes);
				zipOutputStream.closeEntry();
			}
		} finally {
			zipOutputStream.close();
			fileOutputStream.close();
		}
	}

	private String buildDedupManifest(List<String[]> duplicates) throws IOException {
		try {
			org.json.JSONArray pairs = new org.json.JSONArray();
			for (String[] pair : duplicates) {
				pairs.put(new org.json.JSONArray().put(pair[0]).put(pair[1]));
			}
			return new org.json.JSONObject().put("deduplicated", pairs).toString();
		} catch (org.json.JSONException e) {
			throw new IOException(e);
		}
	}

	private static class DedupEntry {
		final File file;
		final String relativePath;

		DedupEntry(File file, String relativePath) {
			this.file = file;
			this.relativePath = relativePath;
		}
	}

	private void writeDedupEntriesToStream(ZipOutputStream zipOutputStream, List<File> files, String parentDir,
			java.security.MessageDigest md5, Map<String, String> seenHashes, List<String[]> duplicates,
			String skipRootEntryName) throws IOException {
		List<DedupEntry> entries = new ArrayList<>();
		collectDedupEntries(files, parentDir, skipRootEntryName, entries);

		// Хешируем только файлы одинакового размера: у файла с уникальным
		// размером дубля быть не может, читать его ради MD5 незачем.
		Map<Long, Integer> sizeCounts = new HashMap<>();
		for (DedupEntry entry : entries) {
			Long size = entry.file.length();
			Integer count = sizeCounts.get(size);
			sizeCounts.put(size, count == null ? 1 : count + 1);
		}

		for (DedupEntry entry : entries) {
			File file = entry.file;
			String relativePath = entry.relativePath;
			Long crc = null;
			if (sizeCounts.get(file.length()) > 1) {
				boolean stored = shouldStoreUncompressed(file);
				FileHashes hashes = computeHashes(file, md5, stored);
				if (stored) {
					crc = hashes.crc;
				}
				String existingPath = seenHashes.get(hashes.md5);
				if (existingPath != null) {
					duplicates.add(new String[] {relativePath, existingPath});
					continue;
				}
				seenHashes.put(hashes.md5, relativePath);
			}
			writeSingleEntry(zipOutputStream, file, relativePath, crc);
		}
	}

	private void collectDedupEntries(List<File> files, String parentDir, String skipRootEntryName,
			List<DedupEntry> entries) throws IOException {
		for (File file : files) {
			if (!file.exists()) {
				throw new FileNotFoundException("File: " + file.getAbsolutePath() + " does NOT exist.");
			}
			if (isJunkFile(file, parentDir)) {
				continue;
			}
			if (file.isDirectory()) {
				collectDedupEntries(Arrays.asList(file.listFiles()), parentDir + file.getName() + "/",
						skipRootEntryName, entries);
				continue;
			}
			String relativePath = parentDir + file.getName();
			if (skipRootEntryName != null && relativePath.equals(skipRootEntryName)) {
				continue;
			}
			entries.add(new DedupEntry(file, relativePath));
		}
	}

	private void writeSingleEntry(ZipOutputStream zipOutputStream, File file, String entryName) throws IOException {
		writeSingleEntry(zipOutputStream, file, entryName, null);
	}

	private void writeSingleEntry(ZipOutputStream zipOutputStream, File file, String entryName, Long crc)
			throws IOException {
		ZipEntry zipEntry = new ZipEntry(entryName);
		boolean stored = shouldStoreUncompressed(file);
		if (stored) {
			zipEntry.setMethod(ZipEntry.STORED);
			zipEntry.setSize(file.length());
			zipEntry.setCrc(crc != null ? crc : computeCrc32(file));
		}
		zipOutputStream.putNextEntry(zipEntry);

		try (FileInputStream fileInputStream = new FileInputStream(file)) {
			byte[] b = new byte[COPY_BUFFER];
			int len;
			while ((len = fileInputStream.read(b)) != -1) {
				zipOutputStream.write(b, 0, len);
			}
		} finally {
			zipOutputStream.closeEntry();
		}
	}

	private static class FileHashes {
		final String md5;
		final long crc;

		FileHashes(String md5, long crc) {
			this.md5 = md5;
			this.crc = crc;
		}
	}

	// MD5 и, если нужен, CRC32 считаются за одно чтение файла.
	private FileHashes computeHashes(File file, java.security.MessageDigest md5, boolean needCrc)
			throws IOException {
		md5.reset();
		java.util.zip.CRC32 crc = needCrc ? new java.util.zip.CRC32() : null;
		try (FileInputStream in = new FileInputStream(file)) {
			byte[] b = new byte[COPY_BUFFER];
			int len;
			while ((len = in.read(b)) != -1) {
				md5.update(b, 0, len);
				if (crc != null) {
					crc.update(b, 0, len);
				}
			}
		}
		StringBuilder sb = new StringBuilder(32);
		for (byte x : md5.digest()) {
			sb.append(String.format("%02x", x));
		}
		return new FileHashes(sb.toString(), crc != null ? crc.getValue() : 0L);
	}

	private void writeZipEntriesToStream(ZipOutputStream zipOutputStream, List<File> files, String parentDir) throws IOException {
		for (File file : files) {
			if (!file.exists()) {
				throw new FileNotFoundException("File: " + file.getAbsolutePath() + " does NOT exist.");
			}

			if (isJunkFile(file, parentDir)) {
				continue;
			}

			if (file.isDirectory()) {
				writeZipEntriesToStream(zipOutputStream, Arrays.asList(file.listFiles()), parentDir
						+ file.getName() + "/");
				continue;
			}

			writeSingleEntry(zipOutputStream, file, parentDir + file.getName());
		}
	}

	private boolean isJunkFile(File file, String parentDir) {
		String name = file.getName();
		if (file.isDirectory()) {
			return false;
		}
		String lower = name.toLowerCase(java.util.Locale.ROOT);
		for (String suffix : ANYWHERE_JUNK_SUFFIXES) {
			if (lower.endsWith(suffix)) {
				return true;
			}
		}
		if (Arrays.asList(ANYWHERE_JUNK_NAMES).contains(lower)) {
			return true;
		}
		if (parentDir.isEmpty()) {
			for (String junk : ROOT_JUNK_FILES) {
				if (lower.equals(junk)) {
					return true;
				}
			}
			if (lower.equals("_recovery_autosave.rscene")) {
				return true;
			}
			if (lower.contains("_autosave") && lower.endsWith(".rscene")) {
				return true;
			}
		}
		return false;
	}

	private boolean shouldStoreUncompressed(File file) {
		String name = file.getName();
		int dot = name.lastIndexOf('.');
		if (dot < 0 || dot == name.length() - 1) {
			return false;
		}
		String ext = name.substring(dot + 1).toLowerCase(java.util.Locale.ROOT);
		return Arrays.asList(STORED_EXTENSIONS).contains(ext);
	}

	private long computeCrc32(File file) throws IOException {
		java.util.zip.CRC32 crc = new java.util.zip.CRC32();
		try (FileInputStream in = new FileInputStream(file)) {
			byte[] b = new byte[COPY_BUFFER];
			int len;
			while ((len = in.read(b)) != -1) {
				crc.update(b, 0, len);
			}
		}
		return crc.getValue();
	}

	public void unzip(File archive, File dstDir) throws IOException {
  		InputStream inputStream = new FileInputStream(archive);
		unzip(inputStream, dstDir);
	}

	public void unzip(InputStream is, File dstDir) throws IOException {
		unzipKeepingEntryInMemory(is, dstDir, null);
	}

	// Распаковывает всё как обычно, кроме одной записи с точным именем
	// memoryEntryName: её байты возвращаются в памяти и на диск она не
	// пишется. Так code.xml собранного приложения не лежит открытым в
	// папке проекта. Возвращает null, если такой записи в архиве нет.
	public byte[] unzipKeepingEntryInMemory(InputStream is, File dstDir, String memoryEntryName)
			throws IOException {
		byte[] memoryEntry = null;
		createDirIfNecessary(dstDir);
		String dstCanonical = dstDir.getCanonicalPath();

		try (ZipInputStream zipInputStream = new ZipInputStream(is)) {
			ZipEntry zipEntry;
			int entryCount = 0;
			long totalUncompressedSize = 0;
			while ((zipEntry = zipInputStream.getNextEntry()) != null) {
				entryCount++;
				if (entryCount > MAX_ENTRY_COUNT) {
					throw new IOException("Zip bomb detected: too many entries (" + entryCount + " > " + MAX_ENTRY_COUNT + ")");
				}

				File zipEntryFile = new File(dstDir, zipEntry.getName());
				if (!zipEntryFile.getCanonicalPath().startsWith(dstCanonical + File.separator)) {
					continue;
				}
				if (zipEntry.isDirectory()) {
					createDirIfNecessary(zipEntryFile);
					continue;
				}

				boolean keepInMemory = memoryEntryName != null
						&& memoryEntryName.equals(zipEntry.getName());
				if (!keepInMemory) {
					zipEntryFile.getParentFile().mkdirs();
				}

				long entrySize = 0;
				ByteArrayOutputStream memoryOut = keepInMemory ? new ByteArrayOutputStream() : null;
				try (OutputStream entryOut = keepInMemory ? memoryOut
						: new FileOutputStream(zipEntryFile)) {
					byte[] b = new byte[COPY_BUFFER];
					int len;
					while ((len = zipInputStream.read(b)) != -1) {
						entryOut.write(b, 0, len);
						entrySize += len;
						if (entrySize > MAX_ENTRY_SIZE) {
							throw new IOException("Entry too large: " + zipEntry.getName()
									+ " (" + entrySize + " bytes exceeds " + MAX_ENTRY_SIZE + ")");
						}
					}
				}
				if (keepInMemory) {
					memoryEntry = memoryOut.toByteArray();
				}

				totalUncompressedSize += entrySize;
				if (totalUncompressedSize > MAX_UNCOMPRESSED_SIZE) {
					throw new IOException("Zip bomb detected: total uncompressed size exceeds "
							+ MAX_UNCOMPRESSED_SIZE + " bytes");
				}

				long compressedSize = zipEntry.getCompressedSize();
				if (compressedSize > 0 && entrySize > compressedSize * MAX_COMPRESSION_RATIO) {
					throw new IOException("Zip bomb detected: compression ratio " + (entrySize / compressedSize)
							+ ":1 exceeds limit of " + MAX_COMPRESSION_RATIO + ":1 for entry: " + zipEntry.getName());
				}
			}
		}
		return memoryEntry;
	}

	public interface UnzipProgressListener {
		void onProgress(int percent, int filesDone, int totalFiles, String currentFile);
		default void checkCancelled() throws IOException {
		}
	}

	public void unzip(File archive, File dstDir, UnzipProgressListener listener) throws IOException {
		createDirIfNecessary(dstDir);

		try (ZipFile zipFile = new ZipFile(archive)) {
			List<ZipEntry> allEntries = new ArrayList<>();
			java.util.Enumeration<? extends ZipEntry> e = zipFile.entries();
			while (e.hasMoreElements()) {
				if (listener != null) listener.checkCancelled();
				allEntries.add(e.nextElement());
			}

			if (allEntries.size() > MAX_ENTRY_COUNT) {
				throw new IOException("Zip bomb detected: too many entries (" + allEntries.size() + " > " + MAX_ENTRY_COUNT + ")");
			}

			String dstCanonical = dstDir.getCanonicalPath();
			List<ZipEntry> fileEntries = new ArrayList<>();
			for (ZipEntry entry : allEntries) {
				if (listener != null) listener.checkCancelled();
				File entryFile = new File(dstDir, entry.getName());
				if (!entryFile.getCanonicalPath().startsWith(dstCanonical + File.separator)) {
					continue;
				}
				if (entry.isDirectory()) {
					createDirIfNecessary(entryFile);
					continue;
				}
				fileEntries.add(entry);
			}

			int totalFiles = fileEntries.size();
			if (totalFiles == 0) {
				return;
			}

			// Один поток: ZipFile всё равно не даёт читать записи параллельно
			// без отдельного ZipFile на поток, а очередь на synchronized только
			// добавляла накладные расходы.
			long totalUncompressed = 0;
			int done = 0;
			byte[] buffer = new byte[COPY_BUFFER];
			for (ZipEntry entry : fileEntries) {
				File zipEntryFile = new File(dstDir, entry.getName());
				zipEntryFile.getParentFile().mkdirs();

				long entrySize = 0;
				try (InputStream in = zipFile.getInputStream(entry);
						FileOutputStream out = new FileOutputStream(zipEntryFile)) {
					int len;
					while ((len = in.read(buffer)) != -1) {
						if (listener != null) listener.checkCancelled();
						out.write(buffer, 0, len);
						entrySize += len;
						if (entrySize > MAX_ENTRY_SIZE) {
							throw new IOException("Entry too large: " + entry.getName()
									+ " (" + entrySize + " bytes exceeds " + MAX_ENTRY_SIZE + ")");
						}
					}
				}

				long compressedSize = entry.getCompressedSize();
				if (compressedSize > 0 && entrySize > compressedSize * MAX_COMPRESSION_RATIO) {
					throw new IOException("Zip bomb detected: compression ratio "
							+ (entrySize / compressedSize) + ":1 exceeds limit for entry: " + entry.getName());
				}

				totalUncompressed += entrySize;
				if (totalUncompressed > MAX_UNCOMPRESSED_SIZE) {
					throw new IOException("Zip bomb detected: total uncompressed size exceeds "
							+ MAX_UNCOMPRESSED_SIZE + " bytes");
				}

				done++;
				if (listener != null) {
					int pct = done * 100 / totalFiles;
					listener.onProgress(pct, done, totalFiles, entry.getName());
				}
			}
		}
	}

	private void createDirIfNecessary(File dir) throws IOException {
		if (!dir.exists() && !dir.mkdir()) {
			throw new IOException("Could NOT create Dir: " + dir.getAbsolutePath());
		}
	}
}
