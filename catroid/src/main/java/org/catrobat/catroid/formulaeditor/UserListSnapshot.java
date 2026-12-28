/*
 * Catroid: An on-device visual programming system for Android devices
 * Copyright (C) 2010-2026 The Catrobat Team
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
 * along with this program. If not, see <http://www.gnu.org/licenses/>.
 */
package org.catrobat.catroid.formulaeditor;

import com.google.gson.annotations.SerializedName;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class UserListSnapshot implements Serializable {
    private static final long serialVersionUID = 1L;

    @SerializedName("values")
    private final List<Object> values;
    @SerializedName("numericItems")
    private final List<Boolean> numericItems;

    public UserListSnapshot(UserList list) {
        UserListValues snapshot = new UserListValues(list.getValue());
        values = new ArrayList<>(snapshot.size());
        for (Object value : snapshot) {
            values.add(UserListNumberCodec.encode(value));
        }
        numericItems = snapshot.getNumericItems();
    }

    public List<Object> getValues() {
        return Collections.unmodifiableList(values);
    }

    public List<Boolean> getNumericItems() {
        return Collections.unmodifiableList(numericItems);
    }

    public boolean restoreTo(UserList list) {
        if (values == null) {
            return false;
        }
        list.setValue(values, numericItems);
        return true;
    }
}
