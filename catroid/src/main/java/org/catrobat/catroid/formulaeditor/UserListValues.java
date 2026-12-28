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

import java.io.Serializable;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.RandomAccess;

final class UserListValues extends AbstractList<Object> implements RandomAccess, Serializable {
    private static final long serialVersionUID = 1L;

    private final List<FormulaEvaluation> items;

    UserListValues() {
        items = new ArrayList<>();
    }

    UserListValues(Collection<?> values) {
        this();
        addAll(values);
    }

    UserListValues(List<Object> values, List<Boolean> numericItems) {
        this();
        boolean aligned = numericItems != null && values.size() == numericItems.size();
        for (int i = 0; i < values.size(); i++) {
            boolean numeric = aligned && Boolean.TRUE.equals(numericItems.get(i));
            Object value = numeric ? UserListNumberCodec.decode(values.get(i)) : values.get(i);
            items.add(FormulaEvaluation.withNumberLiteral(value, numeric));
        }
    }

    private UserListValues(List<FormulaEvaluation> items) {
        this.items = items;
    }

    @Override
    public Object get(int index) {
        return items.get(index).getValue();
    }

    FormulaEvaluation getWithType(int index) {
        return items.get(index);
    }

    @Override
    public int size() {
        return items.size();
    }

    @Override
    public Object set(int index, Object value) {
        return setEvaluated(index, FormulaEvaluation.of(value));
    }

    Object setEvaluated(int index, FormulaEvaluation value) {
        return items.set(index, value).getValue();
    }

    @Override
    public void add(int index, Object value) {
        addEvaluated(index, FormulaEvaluation.of(value));
    }

    void addEvaluated(int index, FormulaEvaluation value) {
        items.add(index, value);
        modCount++;
    }

    @Override
    public boolean addAll(Collection<?> values) {
        return addAll(size(), values);
    }

    @Override
    public boolean addAll(int index, Collection<?> values) {
        List<FormulaEvaluation> additions = new ArrayList<>();
        if (values instanceof UserListValues) {
            additions.addAll(((UserListValues) values).items);
        } else {
            for (Object value : values) {
                additions.add(FormulaEvaluation.of(value));
            }
        }
        boolean changed = items.addAll(index, additions);
        if (changed) {
            modCount++;
        }
        return changed;
    }

    @Override
    public Object remove(int index) {
        Object previous = items.remove(index).getValue();
        modCount++;
        return previous;
    }

    @Override
    protected void removeRange(int fromIndex, int toIndex) {
        items.subList(fromIndex, toIndex).clear();
        modCount++;
    }

    @Override
    public List<Object> subList(int fromIndex, int toIndex) {
        return new UserListValues(items.subList(fromIndex, toIndex));
    }

    @Override
    @SuppressWarnings("unchecked")
    public void sort(Comparator<? super Object> comparator) {
        Comparator<Object> order = comparator != null ? comparator::compare
                : (left, right) -> ((Comparable<Object>) left).compareTo(right);
        items.sort((left, right) -> order.compare(left.getValue(), right.getValue()));
        modCount++;
    }

    void reverse() {
        Collections.reverse(items);
    }

    void shuffle() {
        Collections.shuffle(items);
    }

    List<Boolean> getNumericItems() {
        List<Boolean> numericItems = new ArrayList<>(size());
        for (FormulaEvaluation item : items) {
            numericItems.add(item.isNumeric());
        }
        return numericItems;
    }
}
