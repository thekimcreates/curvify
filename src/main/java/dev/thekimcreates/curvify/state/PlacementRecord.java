package dev.thekimcreates.curvify.state;

import dev.thekimcreates.curvify.placement.Panel;
import dev.thekimcreates.curvify.placement.PlacementConfig;
import dev.thekimcreates.curvify.placement.PlatformOffset;
import dev.thekimcreates.curvify.placement.PsdType;
import net.minecraft.block.BlockState;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtHelper;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtString;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public record PlacementRecord(
        PlacementConfig config,
        Map<BlockPos, BlockState> originalStates,
        Map<BlockPos, Identifier> expectedBlocks,
        List<Panel> panels
) {
    private static final String CONFIG = "Config";
    private static final String PATTERN = "Pattern";
    private static final String PLATFORM = "Platform";
    private static final String START_FAR = "StartFar";
    private static final String LEFT_SIDE = "LeftSide";
    private static final String START_CAPS = "StartCaps";
    private static final String END_CAPS = "EndCaps";
    private static final String OFFSET_X = "OffsetX", OFFSET_Y = "OffsetY", OFFSET_Z = "OffsetZ";
    private static final String ORIGINALS = "Originals";
    private static final String EXPECTED = "Expected";
    private static final String POS = "Pos";
    private static final String STATE = "State";
    private static final String BLOCK = "Block";

    public PlacementRecord {
        originalStates = Map.copyOf(originalStates);
        expectedBlocks = Map.copyOf(expectedBlocks);
        panels = List.copyOf(panels);
    }

    public NbtCompound toNbt() {
        final NbtCompound root = new NbtCompound();
        final NbtCompound configNbt = new NbtCompound();
        configNbt.put(PATTERN, writeSlots(config.pattern()));
        configNbt.putString(PLATFORM, config.platformBlockItemId().toString());
        configNbt.putBoolean(START_FAR, config.startFar());
        configNbt.putBoolean(LEFT_SIDE, config.leftSide());
        configNbt.put(START_CAPS, writeSlots(config.startCaps()));
        configNbt.put(END_CAPS, writeSlots(config.endCaps()));
        configNbt.putDouble(OFFSET_X, config.offset().x());
        configNbt.putInt(OFFSET_Y, config.offset().y());
        configNbt.putDouble(OFFSET_Z, config.offset().z());
        root.put(CONFIG, configNbt);

        final NbtList originalsNbt = new NbtList();
        originalStates.forEach((pos, state) -> {
            final NbtCompound entry = new NbtCompound();
            entry.putLong(POS, pos.asLong());
            entry.put(STATE, NbtHelper.fromBlockState(state));
            originalsNbt.add(entry);
        });
        root.put(ORIGINALS, originalsNbt);

        final NbtList expectedNbt = new NbtList();
        expectedBlocks.forEach((pos, blockId) -> {
            final NbtCompound entry = new NbtCompound();
            entry.putLong(POS, pos.asLong());
            entry.putString(BLOCK, blockId.toString());
            expectedNbt.add(entry);
        });
        root.put(EXPECTED, expectedNbt);
        root.putByteArray("PanelsV1", PanelCodec.encode(panels));
        return root;
    }

    public static PlacementRecord fromNbt(NbtCompound root) {
        final NbtCompound configNbt = root.getCompound(CONFIG);
        final List<PsdType> pattern = readSlots(configNbt, PATTERN, PlacementConfig.MAX_PATTERN_SLOTS);
        final PlacementConfig config = new PlacementConfig(
                configNbt.contains(PATTERN) ? pattern : PlacementConfig.DEFAULT.pattern(),
                new Identifier(configNbt.getString(PLATFORM)),
                configNbt.getBoolean(START_FAR),
                configNbt.getBoolean(LEFT_SIDE),
                readCaps(configNbt, START_CAPS, "StartCap"),
                readCaps(configNbt, END_CAPS, "EndCap"),
                new PlatformOffset(configNbt.getDouble(OFFSET_X), configNbt.getInt(OFFSET_Y), configNbt.getDouble(OFFSET_Z))
        );

        final Map<BlockPos, BlockState> originals = new LinkedHashMap<>();
        final NbtList originalsNbt = root.getList(ORIGINALS, NbtElement.COMPOUND_TYPE);
        for (int index = 0; index < originalsNbt.size(); index++) {
            final NbtCompound entry = originalsNbt.getCompound(index);
            originals.put(
                    BlockPos.fromLong(entry.getLong(POS)),
                    NbtHelper.toBlockState(Registries.BLOCK.getReadOnlyWrapper(), entry.getCompound(STATE))
            );
        }

        final Map<BlockPos, Identifier> expected = new LinkedHashMap<>();
        final NbtList expectedNbt = root.getList(EXPECTED, NbtElement.COMPOUND_TYPE);
        for (int index = 0; index < expectedNbt.size(); index++) {
            final NbtCompound entry = expectedNbt.getCompound(index);
            expected.put(BlockPos.fromLong(entry.getLong(POS)), new Identifier(entry.getString(BLOCK)));
        }

        // Older records may have no geometry. Save again to upgrade only that rail.
        return new PlacementRecord(config, originals, expected, PanelCodec.decode(root.getByteArray("PanelsV1")));
    }

    private static NbtList writeSlots(List<PsdType> slots) {
        NbtList result = new NbtList();
        slots.forEach(type -> result.add(NbtString.of(type.itemId().toString())));
        return result;
    }

    private static List<PsdType> readSlots(NbtCompound config, String key, int limit) {
        NbtList entries = config.getList(key, NbtElement.STRING_TYPE);
        List<PsdType> slots = new ArrayList<>();
        for (int i = 0; i < Math.min(limit, entries.size()); i++) {
            PsdType.fromItemId(Identifier.tryParse(entries.getString(i))).ifPresent(slots::add);
        }
        return slots;
    }

    private static List<PsdType> readCaps(NbtCompound config, String key, String legacy) {
        if (config.contains(key, NbtElement.LIST_TYPE)) return readSlots(config, key, PlacementConfig.MAX_CAP_SLOTS);
        // The original single-slot build saved one optional item ID per end.
        return PsdType.fromItemId(Identifier.tryParse(config.getString(legacy))).stream().toList();
    }
}
