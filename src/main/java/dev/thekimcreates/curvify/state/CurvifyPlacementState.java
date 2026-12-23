package dev.thekimcreates.curvify.state;

import net.minecraft.datafixer.DataFixTypes;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.PersistentState;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

public final class CurvifyPlacementState extends PersistentState {
    public static final String STORAGE_KEY = "curvify_placements";
    private static final String PLACEMENTS = "Placements";
    private static final Type<CurvifyPlacementState> TYPE = new Type<>(
            CurvifyPlacementState::new,
            CurvifyPlacementState::fromNbt,
            DataFixTypes.SAVED_DATA_MAP_DATA
    );

    private final Map<String, PlacementRecord> placements = new LinkedHashMap<>();
    public final PanelIndex index = new PanelIndex();

    public void forEach(java.util.function.BiConsumer<String, PlacementRecord> consumer) {
        placements.forEach(consumer);
    }

    public CurvifyPlacementState() {
    }

    private CurvifyPlacementState(NbtCompound nbt) {
        final NbtCompound placementsNbt = nbt.getCompound(PLACEMENTS);
        placementsNbt.getKeys().forEach(railId -> {
            try {
                PlacementRecord record = PlacementRecord.fromNbt(placementsNbt.getCompound(railId));
                placements.put(railId, record);
                index.add(railId, record.panels(), record.config().platformBlockItemId());
            } catch (RuntimeException error) {
                dev.thekimcreates.curvify.Curvify.LOGGER.warn("Cannot read placement {}", railId, error);
            }
        });
    }

    public Optional<PlacementRecord> get(String railId) {
        return Optional.ofNullable(placements.get(railId));
    }

    public void put(String railId, PlacementRecord record) {
        // Server and client must collide against exactly the same coordinates,
        // including the float quantisation used by the saved/wire format.
        record = new PlacementRecord(record.config(), record.originalStates(), record.expectedBlocks(),
                PanelCodec.decode(PanelCodec.encode(record.panels())));
        PlacementRecord old = placements.put(railId, record);
        if (old != null) index.remove(old.panels());
        index.add(railId, record.panels(), record.config().platformBlockItemId());
        markDirty();
    }

    public Optional<PlacementRecord> remove(String railId) {
        final PlacementRecord removed = placements.remove(railId);
        if (removed != null) {
            index.remove(removed.panels());
            markDirty();
        }
        return Optional.ofNullable(removed);
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt) {
        final NbtCompound placementsNbt = new NbtCompound();
        placements.forEach((railId, record) -> placementsNbt.put(railId, record.toNbt()));
        nbt.put(PLACEMENTS, placementsNbt);
        return nbt;
    }

    public static CurvifyPlacementState get(ServerWorld world) {
        return world.getPersistentStateManager().getOrCreate(TYPE, STORAGE_KEY);
    }

    private static CurvifyPlacementState fromNbt(NbtCompound nbt) {
        return new CurvifyPlacementState(nbt);
    }
}
