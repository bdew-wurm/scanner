package net.bdew.wurm.scanner;

import com.wurmonline.client.renderer.Color;
import com.wurmonline.client.renderer.cell.CellRenderable;
import com.wurmonline.client.renderer.cell.CreatureCellRenderable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

final class MapMarkers {
    private static final byte TYPE = 0;
    private static final Logger logger = Logger.getLogger(MapMarkers.class.getName());
    private static final AtomicBoolean lookupFailureLogged = new AtomicBoolean();
    private static final Method add;
    private static final Method remove;
    private static final String serverTag;
    private static final Map<String, List<Icon>> icons;
    private static final Map<Long, Marker> added = new HashMap<>();

    static {
        Method tmpAdd = null;
        Method tmpRemove = null;
        String tmpTag = null;
        Map<String, List<Icon>> tmpIcons = Collections.emptyMap();
        try {
            Class<?> annotations = Class.forName("com.sklotopolis.mod.client.graphics.map.MapAnnotations");
            tmpAdd = annotations.getMethod("add", long.class, byte.class, String.class, int.class, int.class, String.class, byte.class);
            tmpRemove = annotations.getMethod("remove", long.class, byte.class);
            tmpTag = (String) annotations.getField("SERVER_TAG").get(null);
            tmpIcons = loadIcons();
        } catch (Exception e) {
            if (e instanceof ClassNotFoundException)
                logger.log(Level.INFO, "SkloGraphics map integration not found");
            else
                logger.log(Level.WARNING, "Unable to initialize SkloGraphics map integration", e);
        }
        add = tmpAdd;
        remove = tmpRemove;
        serverTag = tmpTag;
        icons = tmpIcons;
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

    private static Map<String, List<Icon>> loadIcons() throws ReflectiveOperationException {
        Class<?> atlas = Class.forName("com.wurmonline.client.renderer.gui.SkloMapAtlas");
        Field countField = atlas.getDeclaredField("MARKER_COUNT");
        Method nameMethod = atlas.getDeclaredMethod("markerName", int.class);
        Method rgbMethod = atlas.getDeclaredMethod("markerRgb", int.class);
        countField.setAccessible(true);
        nameMethod.setAccessible(true);
        rgbMethod.setAccessible(true);

        int count = countField.getInt(null);
        if (count < 1 || count > 255) {
            throw new IllegalStateException("Invalid SkloGraphics marker count: " + count);
        }
        Map<String, List<Icon>> result = new HashMap<>();
        for (int id = 1; id <= count; id++) {
            String name = ((String) nameMethod.invoke(null, id)).toLowerCase(Locale.ROOT);
            String shape = name.substring(name.lastIndexOf(' ') + 1);
            int rgb = (Integer) rgbMethod.invoke(null, id);
            result.computeIfAbsent(shape, ignored -> new ArrayList<>()).add(new Icon((byte) id, rgb));
        }
        for (String shape : new String[]{"square", "diamond", "circle", "star"}) {
            if (!result.containsKey(shape)) {
                throw new IllegalStateException("Missing SkloGraphics marker shape: " + shape);
            }
        }
        return result;
    }

    private static byte iconFor(CellRenderable item, ScanEntry entry) {
        if (icons.isEmpty()) return 0;
        try {
            return findIcon(item, entry);
        } catch (RuntimeException | LinkageError e) {
            if (lookupFailureLogged.compareAndSet(false, true)) {
                logger.log(Level.WARNING, "Unable to select a SkloGraphics icon; using icon 0", e);
            }
            return 0;
        }
    }

    private static byte findIcon(CellRenderable item, ScanEntry entry) {
        String shape = item instanceof CreatureCellRenderable
                ? (entry.notify ? "diamond" : "square")
                : (entry.notify ? "star" : "circle");
        Color color = entry.color != null ? entry.color : new Color(item.getOutlineColor());
        Icon closest = null;
        double closestDistance = Double.POSITIVE_INFINITY;
        for (Icon icon : icons.get(shape)) {
            double r = color.r * 255 - ((icon.rgb >> 16) & 0xff);
            double g = color.g * 255 - ((icon.rgb >> 8) & 0xff);
            double b = color.b * 255 - (icon.rgb & 0xff);
            // Give blue-yellow contrast extra weight so pink favors purple over red.
            double distance = r * r + g * g + b * b + (b - g) * ( b - g);
            if (distance < closestDistance) {
                closest = icon;
                closestDistance = distance;
            }
        }
        return Objects.requireNonNull(closest, "No matching SkloGraphics icon").id;
    }

    private static final class Icon {
        private final byte id;
        private final int rgb;

        private Icon(byte id, int rgb) {
            this.id = id;
            this.rgb = rgb;
        }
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
