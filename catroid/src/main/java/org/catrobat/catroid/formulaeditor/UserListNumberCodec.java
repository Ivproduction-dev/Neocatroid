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

import java.util.Collections;
import java.util.Map;

final class UserListNumberCodec {
    private static final String NON_FINITE_NUMBER = "nonFiniteNumber";

    private UserListNumberCodec() {
    }

    static Object encode(Object value) {
        if (value instanceof Number && !Double.isFinite(((Number) value).doubleValue())) {
            return Collections.singletonMap(NON_FINITE_NUMBER, value.toString());
        }
        return value;
    }

    static Object decode(Object value) {
        if (!(value instanceof Map)) {
            return value;
        }
        Map<?, ?> encoded = (Map<?, ?>) value;
        Object number = encoded.get(NON_FINITE_NUMBER);
        if (encoded.size() != 1 || !(number instanceof String)) {
            return value;
        }
        switch ((String) number) {
            case "NaN":
                return Double.NaN;
            case "Infinity":
                return Double.POSITIVE_INFINITY;
            case "-Infinity":
                return Double.NEGATIVE_INFINITY;
            default:
                return value;
        }
    }
}
