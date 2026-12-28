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

import org.catrobat.catroid.content.Project;
import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.formulaeditor.UserData;
import org.catrobat.catroid.formulaeditor.UserList;
import org.catrobat.catroid.formulaeditor.UserListSnapshot;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.catrobat.catroid.common.Constants.DEVICE_LIST_JSON_FILE_NAME;

public class DeviceListAccessor extends DeviceUserDataAccessor {

	private static final Object LOCK = new Object();

	public DeviceListAccessor(File projectDirectory) {
		super(projectDirectory);
	}

	@Override
	protected Object getLock() {
		return LOCK;
	}

	@Override
	protected String getDeviceFileName() {
		return DEVICE_LIST_JSON_FILE_NAME;
	}

	@Override
	protected Object getStoredValue(UserData userData) {
		return new UserListSnapshot((UserList) userData);
	}

	@Override
	protected boolean restoreValue(UserData userData, Object storedValue) {
		UserList list = (UserList) userData;
		if (storedValue instanceof List) {
			list.setValue(new ArrayList<>((List<?>) storedValue));
			return true;
		}
		if (storedValue instanceof Map) {
			Map<?, ?> stored = (Map<?, ?>) storedValue;
			Object values = stored.get("values");
			if (values instanceof List) {
				List<Boolean> numericItems = new ArrayList<>();
				Object flags = stored.get("numericItems");
				if (flags instanceof List) {
					for (Object flag : (List<?>) flags) {
						numericItems.add(Boolean.TRUE.equals(flag));
					}
				}
				list.setValue(new ArrayList<>((List<?>) values), numericItems);
				return true;
			}
		}
		list.reset();
		return false;
	}

	@Override
	public List<? extends UserData> getUserData(Sprite sprite) {
		return sprite.getUserLists();
	}

	@Override
	public List<? extends UserData> getUserData(Project project) {
		return project.getUserLists();
	}
}
