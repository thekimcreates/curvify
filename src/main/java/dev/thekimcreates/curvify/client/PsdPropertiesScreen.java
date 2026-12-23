package dev.thekimcreates.curvify.client;

import dev.thekimcreates.curvify.placement.PlacementConfig;
import dev.thekimcreates.curvify.placement.PlatformOffset;
import dev.thekimcreates.curvify.placement.PsdType;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** A ghost-slot editor: selecting entries never consumes or moves the player's inventory. */
public final class PsdPropertiesScreen extends Screen {
    private static final int PANEL_WIDTH = 320;
    private static final int PANEL_HEIGHT = 240;
    private static final int SLOT = 20;
    private static final int PATTERN = PlacementConfig.MAX_CAP_SLOTS;
    private static final int END = PATTERN + PlacementConfig.MAX_PATTERN_SLOTS;
    private static final int START_X = 5, PATTERN_X = 70, END_X = 255, PATTERN_Y = 125;
    private static final int RESULTS_Y = 89;
    private static final int PLATFORM_X = 110, PLATFORM_Y = 151;
    private static final int OFFSET_Y = 188;
    private static final String[] AXES = {"x", "y", "z"};

    private final Screen previous;
    private final String railId;
    private final PsdType[] slots = new PsdType[END + PlacementConfig.MAX_CAP_SLOTS];
    // Only look up explicitly supported MTR items. Never scan the inventory
    // registry or display a missing item's fallback stack in the PSD palette.
    private final List<PsdType> palette = Arrays.stream(PsdType.values())
            .filter(type -> Registries.ITEM.containsId(type.itemId()))
            .toList();
    private List<PsdType> results = palette;
    private Identifier platform;

    private TextFieldWidget searchField;
    private ButtonWidget frontBackButton;
    private ButtonWidget leftRightButton;
    private ButtonWidget deleteButton;
    private ButtonWidget saveButton;
    private ButtonWidget platformButton;
    private final String[] offsetText = new String[3];
    private final TextFieldWidget[] offsetFields = new TextFieldWidget[3];
    private ButtonWidget resetButton;
    private boolean startFar;
    private boolean leftSide;
    private boolean requestedConfig;
    private boolean waitingForConfig = true;
    private PsdType dragged;
    private int dragOrigin = -1;

    public PsdPropertiesScreen(Screen previous, String railId) {
        super(Text.translatable("curvify.psd_properties"));
        this.previous = previous;
        this.railId = railId;
        applyConfig(PlacementConfig.DEFAULT);
    }

    @Override
    protected void init() {
        final int left = panelLeft();
        final int top = panelTop();
        final int controlWidth = (PANEL_WIDTH - 28) / 3;

        frontBackButton = addDrawableChild(ButtonWidget.builder(frontBackText(), button -> {
            startFar = !startFar;
            button.setMessage(frontBackText());
        }).dimensions(left + 8, top + 24, controlWidth, 20).build());
        frontBackButton.active = !waitingForConfig;

        leftRightButton = addDrawableChild(ButtonWidget.builder(leftRightText(), button -> {
            leftSide = !leftSide;
            button.setMessage(leftRightText());
        }).dimensions(left + 12 + controlWidth, top + 24, controlWidth, 20).build());
        leftRightButton.active = !waitingForConfig;

        deleteButton = addDrawableChild(ButtonWidget.builder(Text.translatable("curvify.delete"), button -> {
            CurvifyClientNetworking.delete(railId);
            returnToPrevious();
        }).dimensions(left + 16 + controlWidth * 2, top + 24, controlWidth, 20).build());
        deleteButton.active = !waitingForConfig;

        String lastQuery = searchField == null ? "" : searchField.getText();
        searchField = new TextFieldWidget(textRenderer, left + 8, top + 51, PANEL_WIDTH - 16, 20, Text.translatable("curvify.search"));
        searchField.setMaxLength(80);
        searchField.setPlaceholder(Text.translatable("curvify.search"));
        searchField.setChangedListener(this::filterCandidates);
        searchField.setText(lastQuery);
        addDrawableChild(searchField);

        platformButton = addDrawableChild(ButtonWidget.builder(Text.translatable("curvify.platform_block"), button -> openPlatformPicker())
                .dimensions(left + 8, top + PLATFORM_Y, 96, SLOT).build());
        platformButton.active = !waitingForConfig;
        for (int i = 0; i < AXES.length; i++) {
            int axis = i;
            Text label = Text.translatable("curvify.offset_" + AXES[i]);
            var field = new TextFieldWidget(textRenderer, left + 9 + i * 82, top + OFFSET_Y, 71, 16, label);
            field.setTooltip(Tooltip.of(Text.translatable("curvify.offset_" + AXES[i] + "_hint")));
            field.setMaxLength(10);
            field.setTextPredicate(value -> value.matches(axis == 1 ? "[+-]?[0-9]*" : "[+-]?[0-9]*(\\.[0-9]{0,4})?"));
            field.setText(offsetText[i]);
            field.setChangedListener(value -> {
                offsetText[axis] = value;
                updateOffsets();
            });
            offsetFields[i] = addDrawableChild(field);
        }
        resetButton = addDrawableChild(ButtonWidget.builder(Text.translatable("curvify.reset_offsets"),
                button -> setOffset(PlatformOffset.ZERO)).dimensions(left + 254, top + OFFSET_Y - 2, 58, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.translatable("curvify.cancel"), button -> returnToPrevious())
                .dimensions(left + PANEL_WIDTH - 172, top + PANEL_HEIGHT - 28, 80, 20)
                .build());
        saveButton = addDrawableChild(ButtonWidget.builder(Text.translatable("curvify.save"), button -> save())
                .dimensions(left + PANEL_WIDTH - 88, top + PANEL_HEIGHT - 28, 80, 20)
                .build());
        updateOffsets();

        if (!requestedConfig) {
            requestedConfig = true;
            CurvifyClientNetworking.requestConfig(railId);
        }
    }

    public void acceptServerConfig(String responseRailId, PlacementConfig config) {
        if (!railId.equals(responseRailId)) {
            return;
        }
        applyConfig(config);
        waitingForConfig = false;
        if (frontBackButton != null) {
            frontBackButton.setMessage(frontBackText());
            frontBackButton.active = true;
        }
        if (leftRightButton != null) {
            leftRightButton.setMessage(leftRightText());
            leftRightButton.active = true;
        }
        if (deleteButton != null) {
            deleteButton.active = true;
        }
        updateOffsets();
        if (platformButton != null) platformButton.active = true;
    }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
        super.renderBackground(context, mouseX, mouseY, delta);
        drawPanel(context, panelLeft(), panelTop());
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        final int left = panelLeft();
        final int top = panelTop();

        final Text stateTitle = Text.literal(title.getString() + " • ")
                .append(Text.translatable(startFar ? "curvify.far" : "curvify.near"))
                .append(" • ")
                .append(Text.translatable(leftSide ? "curvify.left" : "curvify.right"));
        context.drawCenteredTextWithShadow(textRenderer, stateTitle, width / 2, top + 8, 0xFFFFFF);
        drawLabel(context, "curvify.built_in_only", width / 2, top + 76);
        for (int i = 0; i < results.size(); i++) {
            drawPsd(context, results.get(i), left + resultsX() + i * SLOT, top + RESULTS_Y);
        }
        if (results.isEmpty()) drawLabel(context, "curvify.no_results", width / 2, top + RESULTS_Y + 6);

        drawLabel(context, "curvify.start_cap", left + START_X + PATTERN * SLOT / 2, top + 114);
        drawLabel(context, "curvify.psd_pattern", left + PANEL_WIDTH / 2, top + 114);
        drawLabel(context, "curvify.end_cap", left + END_X + PATTERN * SLOT / 2, top + 114);
        for (int i = 0; i < slots.length; i++) {
            drawPsd(context, i == dragOrigin ? null : slots[i], left + slotX(i), top + PATTERN_Y);
        }
        for (int i = 0; i < AXES.length; i++) {
            context.drawText(textRenderer, Text.translatable("curvify.offset_" + AXES[i]),
                    left + 8 + i * 82, top + 176, 0x404040, false);
        }
        String hint = waitingForConfig ? "curvify.loading" : !saveButton.active ? "curvify.offset_invalid" :
                selections(PATTERN, END).isEmpty() ? "curvify.edge_only" : "curvify.drag_hint";
        context.drawText(textRenderer, Text.translatable(hint), left + 8, top + 218,
                waitingForConfig || saveButton.active ? 0x404040 : 0x990000, false);

        ItemStack material = Registries.ITEM.get(platform).getDefaultStack();
        drawSlot(context, left + PLATFORM_X, top + PLATFORM_Y);
        context.drawItem(material, left + PLATFORM_X + 2, top + PLATFORM_Y + 2);
        context.drawText(textRenderer, textRenderer.trimToWidth(material.getName().getString(), PANEL_WIDTH - PLATFORM_X - 34),
                left + PLATFORM_X + 26, top + PLATFORM_Y + 6, 0x404040, false);

        if (dragged == null) renderHoverTooltip(context, mouseX, mouseY);
        else context.drawItem(stack(dragged), mouseX - 8, mouseY - 8);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (waitingForConfig) {
            return super.mouseClicked(mouseX, mouseY, button);
        }
        final int left = panelLeft();
        final int top = panelTop();

        final int resultIndex = slotAt(mouseX - left, mouseY - top, resultsX(), RESULTS_Y, results.size());
        if (resultIndex >= 0 && button == 0) {
            dragged = results.get(resultIndex);
            dragOrigin = -1;
            return true;
        }
        if (button == 0 && inside(mouseX - left, mouseY - top, PLATFORM_X, PLATFORM_Y, SLOT, SLOT)) {
            openPlatformPicker();
            return true;
        }
        int slot = editSlotAt(mouseX, mouseY);
        if (slot >= 0) {
            if (button == 1) {
                slots[slot] = null;
            } else if (button == 0 && slots[slot] != null) {
                dragged = slots[slot];
                dragOrigin = slot;
            }
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (dragged == null || button != 0) return super.mouseReleased(mouseX, mouseY, button);
        int target = editSlotAt(mouseX, mouseY);
        if (target >= 0) {
            if (dragOrigin >= 0) slots[dragOrigin] = slots[target];
            slots[target] = dragged;
        }
        dragged = null;
        dragOrigin = -1;
        return true;
    }

    private void openPlatformPicker() {
        client.setScreen(new PlatformPickerScreen(this, selected -> platform = selected));
    }

    @Override
    public void close() {
        returnToPrevious();
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    private void save() {
        List<PsdType> pattern = selections(PATTERN, END);
        if (waitingForConfig || !saveButton.active || !PlatformPickerScreen.isPlatformItem(platform)) return;
        if (pattern.isEmpty() && Arrays.stream(slots).anyMatch(Objects::nonNull)) {
            client.player.sendMessage(Text.translatable("curvify.clear_caps"), true);
            return;
        }
        PlatformOffset offset = new PlatformOffset(Double.parseDouble(offsetText[0]),
                Integer.parseInt(offsetText[1]), Double.parseDouble(offsetText[2]));
        CurvifyClientNetworking.save(railId, new PlacementConfig(pattern, platform, startFar, leftSide,
                selections(0, PATTERN), selections(END, slots.length), offset));
        returnToPrevious();
    }

    private List<PsdType> selections(int first, int limit) {
        return Arrays.stream(slots, first, limit).filter(Objects::nonNull).toList();
    }

    private void returnToPrevious() {
        MinecraftClient.getInstance().setScreen(previous);
    }

    private void applyConfig(PlacementConfig config) {
        Arrays.fill(slots, null);
        setSlots(0, config.startCaps());
        setSlots(PATTERN, config.pattern());
        setSlots(END, config.endCaps());
        platform = config.platformBlockItemId();
        setOffset(config.offset());
        startFar = config.startFar();
        leftSide = config.leftSide();
    }

    private void setOffset(PlatformOffset offset) {
        offsetText[0] = java.math.BigDecimal.valueOf(offset.x()).stripTrailingZeros().toPlainString();
        offsetText[1] = Integer.toString(offset.y());
        offsetText[2] = java.math.BigDecimal.valueOf(offset.z()).stripTrailingZeros().toPlainString();
        for (int i = 0; i < offsetFields.length; i++) {
            if (offsetFields[i] != null) offsetFields[i].setText(offsetText[i]);
        }
    }

    private void updateOffsets() {
        if (saveButton == null) return;
        boolean valid = true;
        for (int i = 0; i < offsetFields.length; i++) {
            var field = offsetFields[i];
            field.setEditable(!waitingForConfig);
            boolean ok;
            try {
                ok = switch (i) {
                    case 0 -> Math.abs(Double.parseDouble(offsetText[i])) <= PlatformOffset.MAX_X;
                    case 1 -> Math.abs((long) Integer.parseInt(offsetText[i])) <= PlatformOffset.MAX_Y;
                    default -> {
                        double z = Double.parseDouble(offsetText[i]);
                        yield z >= PlatformOffset.MIN_Z && z <= PlatformOffset.MAX_Z;
                    }
                };
            } catch (NumberFormatException ex) {
                ok = false;
            }
            field.setEditableColor(ok ? 0xE0E0E0 : 0xFF6666);
            valid &= ok;
        }
        resetButton.active = !waitingForConfig;
        saveButton.active = !waitingForConfig && valid;
    }

    private void setSlots(int index, List<PsdType> items) {
        for (PsdType item : items) slots[index++] = item;
    }

    private void filterCandidates(String query) {
        String key = query.toLowerCase(Locale.ROOT).trim();
        results = palette.stream()
                .filter(type -> searchName(type).toLowerCase(Locale.ROOT).contains(key))
                .toList();
    }

    private int resultsX() {
        return (PANEL_WIDTH - results.size() * SLOT) / 2;
    }

    private static int slotX(int slot) {
        if (slot < PATTERN) return START_X + slot * SLOT;
        if (slot < END) return PATTERN_X + (slot - PATTERN) * SLOT;
        return END_X + (slot - END) * SLOT;
    }

    private int editSlotAt(double mouseX, double mouseY) {
        double x = mouseX - panelLeft(), y = mouseY - panelTop();
        for (int i = 0; i < slots.length; i++) {
            if (inside(x, y, slotX(i), PATTERN_Y, SLOT, SLOT)) return i;
        }
        return -1;
    }

    private void drawPsd(DrawContext context, PsdType type, int x, int y) {
        drawSlot(context, x, y);
        if (type != null) context.drawItem(stack(type), x + 2, y + 2);
    }

    private void renderHoverTooltip(DrawContext context, int mouseX, int mouseY) {
        int x = mouseX - panelLeft(), y = mouseY - panelTop();
        int result = slotAt(x, y, resultsX(), RESULTS_Y, results.size());
        if (result >= 0) {
            context.drawItemTooltip(textRenderer, stack(results.get(result)), mouseX, mouseY);
            return;
        }
        if (inside(x, y, PLATFORM_X, PLATFORM_Y, SLOT, SLOT)) {
            context.drawItemTooltip(textRenderer, Registries.ITEM.get(platform).getDefaultStack(), mouseX, mouseY);
            return;
        }
        int slot = editSlotAt(mouseX, mouseY);
        if (slot < 0) return;
        if (slots[slot] != null) {
            context.drawItemTooltip(textRenderer, stack(slots[slot]), mouseX, mouseY);
        } else if (slot < PATTERN || slot >= END) {
            context.drawTooltip(textRenderer, Text.translatable(slot < PATTERN ? "curvify.start_hint" : "curvify.end_hint"), mouseX, mouseY);
        }
    }

    private void drawLabel(DrawContext context, String key, int center, int y) {
        Text label = Text.translatable(key);
        context.drawText(textRenderer, label, center - textRenderer.getWidth(label) / 2, y, 0x404040, false);
    }

    private void drawPanel(DrawContext context, int left, int top) {
        context.fill(left - 3, top - 3, left + PANEL_WIDTH + 3, top + PANEL_HEIGHT + 3, 0xFF111111);
        context.fill(left, top, left + PANEL_WIDTH, top + PANEL_HEIGHT, 0xFFC6C6C6);
        context.fill(left + 4, top + 4, left + PANEL_WIDTH - 4, top + 20, 0xFF555555);
    }

    static void drawSlot(DrawContext context, int x, int y) {
        context.fill(x, y, x + SLOT, y + SLOT, 0xFFFFFFFF);
        context.fill(x, y, x + SLOT - 1, y + SLOT - 1, 0xFF373737);
        context.fill(x + 1, y + 1, x + SLOT - 1, y + SLOT - 1, 0xFF8B8B8B);
    }


    private static int slotAt(double mouseX, double mouseY, int x, int y, int count) {
        if (!inside(mouseX, mouseY, x, y, count * SLOT, SLOT)) {
            return -1;
        }
        return ((int) mouseX - x) / SLOT;
    }

    private static boolean inside(double mouseX, double mouseY, int x, int y, int width, int height) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }


    private static ItemStack stack(PsdType type) {
        return Registries.ITEM.get(type.itemId()).getDefaultStack();
    }

    private Text frontBackText() {
        return Text.translatable("curvify.front_back_flip");
    }

    private Text leftRightText() {
        return Text.translatable("curvify.left_right_flip");
    }

    private int panelLeft() {
        return (width - PANEL_WIDTH) / 2;
    }

    private int panelTop() {
        return Math.max(0, (height - PANEL_HEIGHT) / 2);
    }

    private static String searchName(PsdType type) {
        // MTR gives the six items a common name; also search their localized tooltips.
        String section = switch (type.kind()) {
            case DOOR -> "tooltip.mtr.psd_apg_door";
            case GLASS -> "tooltip.mtr.psd_apg_glass";
            case GLASS_END -> "tooltip.mtr.psd_apg_glass_end";
        };
        return stack(type).getName().getString() + " " + Text.translatable(section).getString()
                + " " + type.style() + " MTR PSDs";
    }
}
