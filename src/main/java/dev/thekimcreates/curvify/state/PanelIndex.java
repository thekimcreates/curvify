package dev.thekimcreates.curvify.state;

import dev.thekimcreates.curvify.placement.Panel;
import net.minecraft.block.BlockState;
import net.minecraft.registry.Registries;
import net.minecraft.state.property.Properties;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** The render workers read this while the network client updates whole rails. */
public final class PanelIndex {
    public static final PanelIndex CLIENT = new PanelIndex();
    private static final Identifier TOP = new Identifier("mtr", "psd_top");
    private final Map<BlockPos, Entry> entries = new ConcurrentHashMap<>();

    public void add(List<Panel> panels) {
        for (Panel panel : panels) {
            Entry entry = new Entry(panel);
            for (int i = 0; i < 3; i++) entries.put(panel.base().up(i), entry);
        }
    }

    public void remove(List<Panel> panels) {
        for (Panel panel : panels) {
            for (int i = 0; i < 3; i++) entries.remove(panel.base().up(i));
        }
    }

    public void clear() {
        entries.clear();
    }

    private Entry find(BlockPos pos, BlockState state) {
        Entry entry = entries.get(pos);
        if (entry == null) return null;
        Panel panel = entry.panel;
        Identifier expected = pos.getY() == panel.base().getY() + 2 ? TOP : panel.type().blockId();
        return expected.equals(Registries.BLOCK.getId(state.getBlock()))
                && state.getOrEmpty(Properties.HORIZONTAL_FACING).orElse(null) == panel.facing() ? entry : null;
    }

    public Panel panel(BlockPos pos, BlockState state) {
        Entry entry = find(pos, state);
        return entry == null ? null : entry.panel;
    }

    public VoxelShape shape(BlockPos pos, BlockState state) {
        Entry entry = find(pos, state);
        return entry == null ? null : entry.shape(pos.getY() == entry.panel.base().getY() + 2);
    }

    private static final class Entry {
        final Panel panel;
        private volatile VoxelShape body;
        private volatile VoxelShape top;

        Entry(Panel panel) {
            this.panel = panel;
        }

        VoxelShape shape(boolean header) {
            VoxelShape cached = header ? top : body;
            if (cached != null) return cached;
            // MTR uses the outline for a closed door and returns an empty shape when open.
            // Approximate the rotated wall in short strips for Minecraft's axis-aligned physics.
            VoxelShape result = VoxelShapes.empty();
            double back = header ? -0.25 : -0.125;
            for (int i = 0; i < 8; i++) {
                double minX = 10, maxX = -10, minZ = 10, maxZ = -10;
                for (int j = 0; j < 4; j++) {
                    double u = (i + (j & 1)) / 8.0;
                    double d = j < 2 ? back : 0.125;
                    double x = panel.x(u, d), z = panel.z(u, d);
                    minX = Math.min(minX, x);
                    maxX = Math.max(maxX, x);
                    minZ = Math.min(minZ, z);
                    maxZ = Math.max(maxZ, z);
                }
                result = VoxelShapes.union(result, VoxelShapes.cuboid(minX, 0, minZ, maxX, 1, maxZ));
            }
            if (header) top = result;
            else body = result;
            return result;
        }
    }
}
