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

package org.catrobat.catroid.ui.recyclerview.adapter;

import android.content.Context;
import android.text.format.DateUtils;
import android.view.View;
import android.widget.ImageView;

import org.catrobat.catroid.R;
import org.catrobat.catroid.common.ProjectData;
import org.catrobat.catroid.io.ProjectAndSceneScreenshotLoader;
import org.catrobat.catroid.ui.recyclerview.viewholder.ExtendedViewHolder;
import org.catrobat.catroid.utils.FileMetaDataExtractor;

import java.text.DateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class ProjectAdapter extends ExtendedRVAdapter<ProjectData> {

	private ProjectAndSceneScreenshotLoader loader;
	private final java.util.Map<String, Object[]> detailsCache = new java.util.HashMap<>();

	public ProjectAdapter(List<ProjectData> items) {
		super(items);
	}

	@Override
	public void onBindViewHolder(ExtendedViewHolder holder, int position) {
		Context context = holder.itemView.getContext();
		if (loader == null) {
			int thumbnailWidth = context.getResources().getDimensionPixelSize(R.dimen.project_thumbnail_width);
			int thumbnailHeight = context.getResources().getDimensionPixelSize(R.dimen.project_thumbnail_height);
			loader = new ProjectAndSceneScreenshotLoader(thumbnailWidth, thumbnailHeight);
		}
		ProjectData item = items.get(position);

		holder.title.setText(item.getName());
		String cacheKey = item.getDirectory().getAbsolutePath();
		long dirModified = item.getDirectory().lastModified();
		Object[] cached = detailsCache.get(cacheKey);
		if (cached == null || (Long) cached[0] != dirModified) {
			cached = new Object[] {dirModified,
					loader.getScreenshotSceneName(item.getDirectory()), null};
			if (detailsCache.size() > 512) {
				detailsCache.clear();
			}
			detailsCache.put(cacheKey, cached);
		}
		loader.loadAndShowScreenshot(item.getDirectory().getName(),
				(String) cached[1],
				false,
				holder.image);

		ImageView ripples = holder.itemView.findViewById(R.id.ic_ripples);
		if (ripples != null) {
			ripples.setVisibility(View.GONE);
		}

		if (showDetails) {
			Date lastModified = new Date(item.getLastUsed());
			String lastAccess;
			if (DateUtils.isToday(item.getLastUsed())) {
				lastAccess = context.getString(R.string.last_access_today,
						DateFormat.getTimeInstance(DateFormat.SHORT).format(lastModified));
			} else {
				lastAccess = DateFormat.getDateInstance(DateFormat.MEDIUM).format(lastModified);
			}

			if (cached[2] == null) {
				cached[2] = FileMetaDataExtractor.getSizeAsString(item.getDirectory(), context);
			}
			holder.details.setText(String.format(Locale.getDefault(),
					context.getString(R.string.project_details),
					lastAccess,
					(String) cached[2]));
			holder.details.setVisibility(View.VISIBLE);
		} else {
			holder.details.setVisibility(View.GONE);
		}
	}
}
