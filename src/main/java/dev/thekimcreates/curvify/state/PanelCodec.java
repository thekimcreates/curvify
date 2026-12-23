package dev.thekimcreates.curvify.state;

import dev.thekimcreates.curvify.placement.Panel;
import dev.thekimcreates.curvify.placement.PsdType;
import dev.thekimcreates.curvify.placement.RailPlacementPlanner;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

import java.io.*;
import java.util.ArrayList;
import java.util.List;

/** Same compact, bounded representation in dimension data and on the wire. */
public final class PanelCodec {
    private static final int STRIDE = 8 + 2 + 8 * Float.BYTES;
    public static final int MAX_BYTES = RailPlacementPlanner.MAX_CHANGED_BLOCKS / 4 * STRIDE;
    private static final PsdType[] TYPES = PsdType.values();

    private PanelCodec() {}

    public static byte[] encode(List<Panel> panels) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(panels.size() * STRIDE);
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            for (Panel panel : panels) {
                out.writeLong(panel.base().asLong());
                out.writeByte(panel.type() == null ? 255 : panel.type().ordinal());
                out.writeByte(panel.facing().getId());
                write(out, panel.left());
                write(out, panel.right());
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }

    public static List<Panel> decode(byte[] bytes) {
        if (bytes.length > MAX_BYTES || bytes.length % STRIDE != 0) throw new IllegalArgumentException("Invalid panel data");
        List<Panel> result = new ArrayList<>(bytes.length / STRIDE);
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            while (in.available() > 0) {
                BlockPos pos = BlockPos.fromLong(in.readLong());
                int code = in.readUnsignedByte();
                PsdType type = code == 255 ? null : TYPES[code];
                Panel panel = new Panel(pos, type, Direction.byId(in.readUnsignedByte()), read(in), read(in));
                if (!(panel.width() > 0.01 && panel.width() < 1.01)) throw new IllegalArgumentException("Invalid PSD width");
                result.add(panel);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return List.copyOf(result);
    }

    private static void write(DataOutputStream out, Panel.Edge edge) throws IOException {
        out.writeFloat((float) edge.x());
        out.writeFloat((float) edge.z());
        out.writeFloat((float) edge.nx());
        out.writeFloat((float) edge.nz());
    }

    private static Panel.Edge read(DataInputStream in) throws IOException {
        return new Panel.Edge(in.readFloat(), in.readFloat(), in.readFloat(), in.readFloat());
    }
}
