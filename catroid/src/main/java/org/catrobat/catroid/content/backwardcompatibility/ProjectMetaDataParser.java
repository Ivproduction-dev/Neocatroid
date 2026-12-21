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

package org.catrobat.catroid.content.backwardcompatibility;

import com.thoughtworks.xstream.XStream;
import com.thoughtworks.xstream.annotations.XStreamAlias;

import org.catrobat.catroid.common.ProjectData;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.Serializable;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

public class ProjectMetaDataParser {

	private File xmlFile;
	private byte[] xmlBytes;

	public ProjectMetaDataParser(File xmlFile) {
		this.xmlFile = xmlFile;
	}

	// code.xml только в памяти, на диске его нет. directory это папка
	// проекта с ресурсами, она нужна только как родитель виртуального файла.
	public ProjectMetaDataParser(byte[] xmlBytes, File directory) {
		this.xmlBytes = xmlBytes;
		this.xmlFile = new File(directory, "code.xml");
	}

	public ProjectData getProjectMetaData() throws IOException {
		if (xmlBytes == null && !xmlFile.exists()) {
			throw new FileNotFoundException(xmlFile.getAbsolutePath() + " does not exist.");
		}
		XStream xstream = new XStream();
		XStream.setupDefaultSecurity(xstream);
		xstream.allowTypes(new Class[] { ProjectMetaData.class });
		xstream.processAnnotations(ProjectMetaData.class);
		xstream.ignoreUnknownElements();
		ProjectMetaData metaData = null;
		String headerXml = readHeaderXml();
		if (headerXml != null) {
			try {
				metaData = (ProjectMetaData) xstream.fromXML(headerXml);
				if (metaData == null || metaData.header == null) {
					metaData = null;
				}
			} catch (Exception e) {
				metaData = null;
			}
		}
		if (metaData == null) {
			try {
				metaData = (ProjectMetaData) (xmlBytes != null
						? xstream.fromXML(new ByteArrayInputStream(xmlBytes))
						: xstream.fromXML(xmlFile));
			} catch (Exception e) {
				throw new IOException("Project metadata invalid", e);
			}
		}
		metaData.setFile(xmlFile);
		return new ProjectData(metaData.getName(),
				metaData.getDirectory(),
				metaData.getLanguageVersion(),
				metaData.hasScenes());
	}

	private String readHeaderXml() {
		StringBuilder builder = new StringBuilder();
		try (BufferedReader reader = new BufferedReader(new InputStreamReader(
				xmlBytes != null ? new ByteArrayInputStream(xmlBytes)
						: new FileInputStream(xmlFile), StandardCharsets.UTF_8))) {
			char[] buffer = new char[8192];
			int read;
			while ((read = reader.read(buffer)) != -1) {
				builder.append(buffer, 0, read);
				int headerEnd = builder.indexOf("</header>");
				if (headerEnd != -1) {
					int headerStart = builder.indexOf("<header>");
					if (headerStart == -1 || headerStart > headerEnd) {
						return null;
					}
					return "<program>" + builder.substring(headerStart, headerEnd + 9) + "</program>";
				}
				if (builder.length() > 262144) {
					return null;
				}
			}
		} catch (IOException e) {
			return null;
		}
		return null;
	}

	@XStreamAlias("program")
	private static class ProjectMetaData implements Serializable {

		private static final long serialVersionUID = 1L;

		private XmlHeaderMetaData header;
		private File xmlFile;

		public String getName() {
			return header.programName;
		}

		public void setFile(File xmlFile) {
			this.xmlFile = xmlFile;
		}

		public File getDirectory() {
			return xmlFile.getParentFile();
		}

		public double getLanguageVersion() {
			return header.catrobatLanguageVersion;
		}

		public boolean hasScenes() {
			return header.scenesEnabled;
		}

		private static final class XmlHeaderMetaData implements Serializable {

			private static final long serialVersionUID = 1L;

			private String programName;
			private double catrobatLanguageVersion;
			private boolean scenesEnabled = false;
		}
	}
}
