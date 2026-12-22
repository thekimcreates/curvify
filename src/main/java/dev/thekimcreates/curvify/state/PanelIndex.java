package dev.thekimcreates.curvify.state;

import dev.thekimcreates.curvify.placement.CurvedShapes;
import dev.thekimcreates.curvify.placement.Panel;
import dev.thekimcreates.curvify.placement.PsdType;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.item.BlockItem;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** The render workers read this while the network client updates whole rails. */
public final class PanelIndex {
    public static final PanelIndex CLIENT = new PanelIndex();
    private static final Identifier TOP = new Identifier("mtr", "psd_top");
    private static final java.util.Set<Block> CANDIDATES = ConcurrentHashMap.newKeySet();

    public static boolean candidate(Block block) {
        return CANDIDATES.contains(block);
    }
    private final Map<BlockPos, Entry> entries = new ConcurrentHashMap<>();
    private final Map<Block, Integer> materials = new ConcurrentHashMap<>();

    public static PanelIndex forView(BlockView view) {
        if (view instanceof World world && world.isClient) return CLIENT;
        if (view instanceof ServerWorld world && world.getServer().isOnThread()) return CurvifyPlacementState.get(world).index;
        return null;
    }

    public void add(String railId, List<Panel> panels, Identifier item) {
        Block edge = Registries.ITEM.get(item) instanceof BlockItem block ? block.getBlock() : null;
        if (edge != null) CANDIDATES.add(edge);
        if (edge != null && !panels.isEmpty()) materials.merge(edge, panels.size(), Integer::sum);
        for (int p = 0; p < panels.size(); p++) {
            Panel panel = panels.get(p);
            Entry entry = new Entry(railId, panel, edge);
            if (panel.type().kind() == PsdType.Kind.DOOR && p > 0) {
                Entry prev = entries.get(panels.get(p - 1).base());
                if (prev != null && prev.panel.type().kind() == PsdType.Kind.DOOR && prev.mate == null) {
                    prev.mate = entry;
                    entry.mate = prev;
                    entry.right = panel.base().equals(prev.panel.base().offset(panel.facing().rotateYClockwise()));
                    prev.right = !entry.right;
                }
            }
            for (int i = -1; i < 3; i++) entries.put(panel.base().up(i), entry);
        }
    }

    public void remove(List<Panel> panels) {
        for (Panel panel : panels) {
            Entry entry = entries.remove(panel.base().down());
            if (entry != null && entry.edge != null) materials.computeIfPresent(entry.edge, (key, count) -> count == 1 ? null : count - 1);
            for (int i = 0; i < 3; i++) entries.remove(panel.base().up(i));
        }
    }

    public void clear() {
        entries.clear();
        materials.clear();
    }

    public boolean isEdgeMaterial(Block block) {
        return materials.containsKey(block);
    }

    public boolean hasAnchor(BlockPos pos) {
        return !entries.isEmpty() && entries.containsKey(pos);
    }

    public boolean isEdge(BlockPos pos, BlockState state) {
        if (!isEdgeMaterial(state.getBlock())) return false;
        Entry entry = entries.get(pos);
        return entry != null && pos.getY() == entry.panel.base().getY() - 1 && state.isOf(entry.edge);
    }

    public Entry find(BlockPos pos, BlockState state) {
        Entry entry = entries.get(pos);
        if (entry == null) return null;
        Panel panel = entry.panel;
        int layer = pos.getY() - panel.base().getY();
        if (layer == -1) return state.isOf(entry.edge) ? entry : null;
        Identifier expected = layer == 2 ? TOP : panel.type().blockId();
        return expected.equals(Registries.BLOCK.getId(state.getBlock()))
                && state.getOrEmpty(Properties.HORIZONTAL_FACING).orElse(null) == panel.facing() ? entry : null;
    }

    public Panel panel(BlockPos pos, BlockState state) {
        Entry entry = find(pos, state);
        return entry == null ? null : entry.panel;
    }

    public VoxelShape shape(BlockPos pos, BlockState state) {
        Entry entry = find(pos, state);
        if (entry == null) return null;
        int layer = pos.getY() - entry.panel.base().getY();
        if (entry.endShapes != null && layer >= 0) {
            return entry.endShapes.computeIfAbsent(state, key -> CurvedShapes.glassEnd(entry.panel, key, layer == 2));
        }
        return entry.shape(layer);
    }

    public static final class Entry {
        public final String railId;
        public final Panel panel;
        private final Block edge;
        private final Map<BlockState, VoxelShape> endShapes;
        private boolean right;
        private Entry mate;
        private volatile VoxelShape body, top;
        private VoxelShape source, floor;

        // Collision can delegate to outline, and the two-argument collision
        // method can delegate to the three-argument one. Never bend twice.
        public VoxelShape warp(VoxelShape original) {
            if (original == floor || original.isEmpty()) return original;
            if (source != original && (source == null || !source.getBoundingBoxes().equals(original.getBoundingBoxes()))) {
                floor = CurvedShapes.edge(panel, original);
            }
            source = original;
            return floor;
        }
        private int lastStep;
        private VoxelShape partial;
        private long reportedAt = -100;
        private int reportedStep;

        public void report(long time, int step) {
            reportedAt = time;
            reportedStep = step;
        }

        public double reported(long time) {
            Entry left = right && mate != null ? mate : this;
            return time - left.reportedAt <= 10 ? left.reportedStep / 32.0 : 0;
        }

        Entry(String railId, Panel panel, Block edge) {
            this.railId = railId;
            this.panel = panel;
            this.edge = edge;
            this.endShapes = panel.type().kind() == PsdType.Kind.GLASS_END ? new ConcurrentHashMap<>() : null;
        }

        public BlockPos pair() {
            return right && mate != null ? mate.panel.base() : panel.base();
        }

        public BlockPos other() {
            return mate == null ? panel.base() : mate.panel.base();
        }

        public VoxelShape moving(double value) {
            int step = Math.max(0, Math.min(32, (int) Math.floor(value * 32)));
            if (step == 0) return shape(0);
            if (step != lastStep) {
                partial = CurvedShapes.panel(panel, false, step / 32.0, right);
                lastStep = step;
            }
            return partial;
        }

        private VoxelShape shape(int layer) {
            if (layer == -1) return floor;
            if (layer == 2) {
                if (top == null) top = CurvedShapes.panel(panel, true, 0, false);
                return top;
            }
            if (body == null) body = CurvedShapes.panel(panel, false, 0, false);
            return body;
        }
    }
}
