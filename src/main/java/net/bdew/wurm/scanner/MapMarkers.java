package net.bdew.wurm.scanner;

import com.wurmonline.client.renderer.cell.CellRenderable;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;

final class MapMarkers {
    private static final byte TYPE = 0;
    private static final Method add;
    private static final Method remove;
    private static final String serverTag;
    private static final Map<Long, Marker> added = new HashMap<>();

    static {
        Method addMethod = null;
        Method removeMethod = null;
        String tag = null;
        try {
            Class<?> annotations = Class.forName("com.sklotopolis.mod.client.graphics.map.MapAnnotations");
            addMethod = annotations.getMethod("add", long.class, byte.class, String.class, int.class, int.class, String.class, byte.class);
            removeMethod = annotations.getMethod("remove", long.class, byte.class);
            tag = (String) annotations.getField("SERVER_TAG").get(null);
        } catch (ClassNotFoundException ignored) {
            // SkloGraphics is optional.
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Unable to initialize SkloGraphics map integration", e);
        }
        add = addMethod;
        remove = removeMethod;
        serverTag = tag;
    }

    private MapMarkers() {
    }

    static boolean isAvailable() {
        return add != null;
    }

    static void update(Map<Long, Marker> current) {
        if (!isAvailable()) return;
        try {
            Iterator<Long> ids = added.keySet().iterator();
            while (ids.hasNext()) {
                long id = ids.next();
                if (!current.containsKey(id)) {
                    remove.invoke(null, id, TYPE);
                    ids.remove();
                }
            }
            for (Map.Entry<Long, Marker> entry : current.entrySet()) {
                Marker marker = entry.getValue();
                if (!marker.equals(added.get(entry.getKey()))) {
                    add.invoke(null, entry.getKey(), TYPE, serverTag, marker.x, marker.y, marker.name, marker.icon);
                    added.put(entry.getKey(), marker);
                }
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Unable to update SkloGraphics map markers", e);
        }
    }

    private static byte iconFor(CellRenderable item, ScanEntry entry) {
        return 0;
    }

    static final class Marker {
        private final int x;
        private final int y;
        private final String name;
        private final byte icon;

        Marker(CellRenderable item, ScanEntry entry) {
            x = (int) (item.getXPos() / 4);
            y = (int) (item.getYPos() / 4);
            name = item.getHoverName();
            icon = iconFor(item, entry);
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Marker)) return false;
            Marker marker = (Marker) other;
            return x == marker.x && y == marker.y && icon == marker.icon && Objects.equals(name, marker.name);
        }

        @Override
        public int hashCode() {
            return Objects.hash(x, y, name, icon);
        }
    }
}
