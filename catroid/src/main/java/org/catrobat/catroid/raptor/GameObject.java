package org.catrobat.catroid.raptor;

import java.util.AbstractList;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.RandomAccess;
import java.util.function.Predicate;

public class GameObject {
    public String id;
    public String name;
    public boolean isActive = true;
    public TransformComponent transform = new TransformComponent();
    public ComponentList components = new ComponentList();

    public String parentId = null;
    public List<String> childrenIds = new ArrayList<>();

    public transient boolean isPrefabInstance = false;
    transient boolean pendingRebuild;

    public GameObject() {}

    public GameObject(String name) {
        this.id = name;
        this.name = name;
    }

    public boolean addComponent(Component component) {
        if (component == null) return false;
        if (component instanceof KeyframeComponent) {
            KeyframeComponent keyframeComp = (KeyframeComponent) component;
            if (keyframeComp.keyframes.isEmpty()) {
                KeyframeData initialFrame = new KeyframeData();
                initialFrame.time = 0f;
                initialFrame.position.set(this.transform.position);
                initialFrame.rotation.set(this.transform.rotation);
                initialFrame.scale.set(this.transform.scale);
                keyframeComp.keyframes.add(initialFrame);
            }
        }
        components.add(component);
        return true;
    }

    public <T extends Component> T getComponent(Class<T> type) {
        return components.first(type);
    }

    <T extends Component> void replaceComponent(Class<T> type, T component) {
        synchronized (components) {
            if (getComponent(type) == component) return;
            components.removeIf(type::isInstance);
            if (component != null) addComponent(component);
        }
    }

    public <T extends Component> boolean hasComponent(Class<T> type) {
        return getComponent(type) != null;
    }

    public <T extends Component> List<T> getComponents(Class<T> type) {
        List<T> foundComponents = new ArrayList<>();
        synchronized (components) {
            for (Component c : components) {
                if (type.isInstance(c)) foundComponents.add(type.cast(c));
            }
        }
        return foundComponents;
    }

    public static final class ComponentList extends AbstractList<Component> implements RandomAccess {
        private final List<Component> entries = new ArrayList<>();
        private final Map<Class<?>, Component> byType = new HashMap<>();

        @Override public synchronized int size() { return entries.size(); }
        @Override public synchronized Component get(int index) { return entries.get(index); }

        @Override public synchronized boolean add(Component component) { return super.add(component); }

        @Override public synchronized boolean removeIf(Predicate<? super Component> predicate) {
            return super.removeIf(predicate);
        }

        @Override
        public synchronized void add(int index, Component component) {
            entries.add(index, component);
            modCount++;
            byType.clear();
        }

        @Override
        public synchronized Component set(int index, Component component) {
            byType.clear();
            return entries.set(index, component);
        }

        @Override
        public synchronized Component remove(int index) {
            Component removed = entries.remove(index);
            modCount++;
            byType.clear();
            return removed;
        }

        synchronized <T extends Component> T first(Class<T> type) {
            if (entries.isEmpty()) return null;
            if (!byType.containsKey(type)) {
                Component first = null;
                for (Component entry : entries) {
                    if (type.isInstance(entry)) {
                        first = entry;
                        break;
                    }
                }
                byType.put(type, first);
            }
            return type.cast(byType.get(type));
        }
    }
}
