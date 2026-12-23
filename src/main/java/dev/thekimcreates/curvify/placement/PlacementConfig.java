package dev.thekimcreates.curvify.placement;

import net.minecraft.network.PacketByteBuf;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public record PlacementConfig(
        List<PsdType> pattern,
        Identifier platformBlockItemId,
        boolean startFar,
        boolean leftSide,
        List<PsdType> startCaps,
        List<PsdType> endCaps,
        PlatformOffset offset
) {
    public static final int MAX_PATTERN_SLOTS = 9;
    public static final int MAX_CAP_SLOTS = 3;
    public static final PlacementConfig DEFAULT = new PlacementConfig(
            List.of(PsdType.DOOR_1, PsdType.GLASS_1, PsdType.GLASS_1, PsdType.GLASS_1),
            new Identifier("mtr:platform_na_1_indented"),
            false,
            false
    );

    public PlacementConfig(List<PsdType> pattern, Identifier platformBlockItemId, boolean startFar, boolean leftSide) {
        this(pattern, platformBlockItemId, startFar, leftSide, List.of(), List.of());
    }

    public PlacementConfig(List<PsdType> pattern, Identifier platformBlockItemId, boolean startFar, boolean leftSide,
                           List<PsdType> startCaps, List<PsdType> endCaps) {
        this(pattern, platformBlockItemId, startFar, leftSide, startCaps, endCaps, PlatformOffset.ZERO);
    }

    public PlacementConfig {
        Objects.requireNonNull(offset, "offset");
        pattern = List.copyOf(Objects.requireNonNull(pattern, "pattern"));
        startCaps = List.copyOf(startCaps);
        endCaps = List.copyOf(endCaps);
        if (startCaps.size() > MAX_CAP_SLOTS || endCaps.size() > MAX_CAP_SLOTS) {
            throw new IllegalArgumentException("Each end supports at most three PSD items");
        }
        platformBlockItemId = Objects.requireNonNull(platformBlockItemId, "platformBlockItemId");
        if (pattern.size() > MAX_PATTERN_SLOTS || (pattern.isEmpty() && (!startCaps.isEmpty() || !endCaps.isEmpty()))) {
            throw new IllegalArgumentException("Clear all PSD slots for a platform-only layout");
        }
    }

    public int patternWidth() {
        return pattern.isEmpty() ? 1 : pattern.stream().mapToInt(PsdType::width).sum();
    }

    public int startWidth() {
        return startCaps.stream().mapToInt(PsdType::width).sum();
    }

    public int capWidth() {
        return startWidth() + endCaps.stream().mapToInt(PsdType::width).sum();
    }

    public void write(PacketByteBuf buffer) {
        writeSlots(buffer, pattern);
        buffer.writeIdentifier(platformBlockItemId);
        buffer.writeBoolean(startFar);
        buffer.writeBoolean(leftSide);
        writeSlots(buffer, startCaps);
        writeSlots(buffer, endCaps);
        buffer.writeDouble(offset.x());
        buffer.writeInt(offset.y());
        buffer.writeDouble(offset.z());
    }

    private static void writeSlots(PacketByteBuf buffer, List<PsdType> slots) {
        buffer.writeVarInt(slots.size());
        slots.forEach(type -> buffer.writeIdentifier(type.itemId()));
    }

    private static List<PsdType> readSlots(PacketByteBuf buffer, int min, int max) {
        final int size = buffer.readVarInt();
        if (size < min || size > max) {
            throw new IllegalArgumentException("Invalid PSD slot count: " + size);
        }

        final List<PsdType> pattern = new ArrayList<>(size);
        for (int index = 0; index < size; index++) {
            final Identifier itemId = buffer.readIdentifier();
            pattern.add(PsdType.fromItemId(itemId)
                    .orElseThrow(() -> new IllegalArgumentException("Unsupported PSD item: " + itemId)));
        }

        return pattern;
    }

    public static PlacementConfig read(PacketByteBuf buffer) {
        return new PlacementConfig(
                readSlots(buffer, 0, MAX_PATTERN_SLOTS),
                buffer.readIdentifier(),
                buffer.readBoolean(),
                buffer.readBoolean(),
                readSlots(buffer, 0, MAX_CAP_SLOTS),
                readSlots(buffer, 0, MAX_CAP_SLOTS),
                new PlatformOffset(buffer.readDouble(), buffer.readInt(), buffer.readDouble())
        );
    }
}
