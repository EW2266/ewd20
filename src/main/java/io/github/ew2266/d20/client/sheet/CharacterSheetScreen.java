package io.github.ew2266.d20.client.sheet;

import io.github.ew2266.d20.rules.combat.AbilityScoreRules.Method;
import io.github.ew2266.d20.server.sheet.SetAbilityScoresPayload;
import io.github.ew2266.d20.server.sheet.SheetViewPayload;
import io.github.ew2266.d20.server.sheet.SyncedSheetState;
import java.util.List;
import java.util.stream.Collectors;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.CommonColors;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The player's character sheet: a view of the latest {@link SheetViewPayload} plus, when the server allows it, an
 * ability score editor (standard array or point buy). The client does no rules maths beyond the editor preview and
 * the displayed ability modifier; the server validates the choice and answers with a fresh payload.
 *
 * <pre>
 *                     Character Sheet
 * Ability Scores                     Level 1
 * Strength      [-] 15 [+]  +2       Proficiency Bonus +2
 * Dexterity     [-] 14 [+]  +2       Armor Class 16
 * ...                                  Chain Mail + Shield
 * [Standard array][Point buy]        Speed 30 ft
 * Points left: 3                     Hit Points 18 / 20
 * [Confirm      ][Cancel   ]         Initiative +2
 *                                    Attacks
 *                                    Iron Sword   +5 to hit, 1d8+3 Slashing
 * </pre>
 * Without the editor the −/+ buttons are hidden and a "Change scores" button (disabled with the reason when the
 * server says no) takes the place of the method row.
 */
public final class CharacterSheetScreen extends Screen {
    private static final int LEFT_W = 168;
    private static final int GAP = 10;
    private static final int MAX_PANEL_W = 440;
    private static final int CONTENT_H = 200;
    private static final int ROW_H = 14;
    private static final int LINE_H = 11;
    private static final int NAME_W = 70;
    private static final int MINUS_X = NAME_W;
    private static final int SCORE_CENTER_X = NAME_W + 14 + 11;
    private static final int PLUS_X = NAME_W + 14 + 22;
    private static final int MOD_X = PLUS_X + 18;
    private static final int HALF_BUTTON_W = (LEFT_W - 4) / 2;
    private static final int HEADER_COLOR = 0xFFFFE080;

    private static final String[] ABILITY_KEYS = {"str", "dex", "con", "int", "wis", "cha"};

    // What the widgets were built for; any change rebuilds them (see tick()).
    private int seenVersion;
    private boolean builtLoaded;
    private List<Integer> builtScores;
    private boolean builtCanEdit;

    private boolean needsRebuild;

    /** Editor draft; null = not editing. Kept across ordinary sheet updates (HP, held item). */
    private ScoreDraft draft;

    private final Button[] minus = new Button[6];
    private final Button[] plus = new Button[6];
    private Button methodArray;
    private Button methodPointBuy;
    private Button confirm;

    private int left;
    private int top;
    private int panelW;
    private int rightX;
    private int rightW;

    public CharacterSheetScreen() {
        super(Component.translatable("ewd20.sheet.title"));
        remember(SyncedSheetState.current());
        seenVersion = SyncedSheetState.version();
    }

    private static SheetViewPayload sheet() { return SyncedSheetState.current(); }

    /** Identity check on purpose: a real payload may equal the placeholder's values. */
    private static boolean loaded(SheetViewPayload p) { return p != SheetViewPayload.NOT_LOADED; }

    private void remember(SheetViewPayload p) {
        builtLoaded = loaded(p);
        builtScores = p.scores();
        builtCanEdit = p.canEdit();
    }

    // ---- layout and widgets ----

    @Override
    protected void init() {
        panelW = Math.min(width - 16, MAX_PANEL_W);
        left = (width - panelW) / 2;
        top = Math.max(6, (height - CONTENT_H) / 2);
        rightX = left + LEFT_W + GAP;
        rightW = left + panelW - rightX;

        SheetViewPayload p = sheet();
        remember(p);
        if (!loaded(p)) return;
        if (!p.canEdit()) draft = null;

        int controlsY = controlsY();
        if (draft != null) {
            for (int i = 0; i < 6; i++) {
                final int ability = i;
                int y = abilityRowY(i);
                minus[i] = addRenderableWidget(Button.builder(Component.literal("-"), b -> {
                    if (draft == null) return;
                    draft.lower(ability);
                    updateEditorStates();
                }).bounds(left + MINUS_X, y, 14, 12).build());
                plus[i] = addRenderableWidget(Button.builder(Component.literal("+"), b -> {
                    if (draft == null) return;
                    draft.raise(ability);
                    updateEditorStates();
                }).bounds(left + PLUS_X, y, 14, 12).build());
            }
            methodArray = addRenderableWidget(Button.builder(Component.translatable("ewd20.sheet.method.standard_array"),
                b -> switchMethod(Method.STANDARD_ARRAY)).bounds(left, controlsY, HALF_BUTTON_W, 16).build());
            methodPointBuy = addRenderableWidget(Button.builder(Component.translatable("ewd20.sheet.method.point_buy"),
                b -> switchMethod(Method.POINT_BUY)).bounds(left + HALF_BUTTON_W + 4, controlsY, HALF_BUTTON_W, 16).build());
            confirm = addRenderableWidget(Button.builder(Component.translatable("ewd20.sheet.confirm"), b -> confirm())
                .bounds(left, controlsY + 34, HALF_BUTTON_W, 16).build());
            addRenderableWidget(Button.builder(Component.translatable("ewd20.sheet.cancel"), b -> {
                draft = null;
                requestRebuild();
            }).bounds(left + HALF_BUTTON_W + 4, controlsY + 34, HALF_BUTTON_W, 16).build());
            updateEditorStates();
        } else {
            Button change = addRenderableWidget(Button.builder(Component.translatable("ewd20.sheet.change_scores"),
                b -> startEditing()).bounds(left, controlsY, LEFT_W, 16).build());
            change.active = p.canEdit();
            if (!p.canEdit()) change.setTooltip(Tooltip.create(Component.translatable("ewd20.sheet.read_only")));
        }
    }

    private int abilityRowY(int i) { return top + 26 + i * ROW_H; }
    private int controlsY() { return abilityRowY(6) + 6; }

    private void updateEditorStates() {
        if (draft == null) return;
        for (int i = 0; i < 6; i++) {
            minus[i].active = draft.canLower(i);
            plus[i].active = draft.canRaise(i);
        }
        methodArray.active = draft.method() != Method.STANDARD_ARRAY;
        methodPointBuy.active = draft.method() != Method.POINT_BUY;
        confirm.active = draft.isValid() && sheet().canEdit();
    }

    private void startEditing() {
        List<Integer> current = sheet().scores();
        ScoreDraft array = ScoreDraft.start(Method.STANDARD_ARRAY, current);
        if (array.scores().equals(current)) {
            draft = array;
        } else {
            ScoreDraft pointBuy = ScoreDraft.start(Method.POINT_BUY, current);
            draft = pointBuy.scores().equals(current) ? pointBuy : array;
        }
        requestRebuild();
    }

    private void switchMethod(Method method) {
        if (draft == null) return;
        draft = ScoreDraft.start(method, sheet().scores());
        requestRebuild();
    }

    private void confirm() {
        if (draft == null || !draft.isValid()) return;
        ClientPacketListener connection = minecraft == null ? null : minecraft.getConnection();
        // Server without the mod: ICommonPacketListener.hasChannel (ICommonPacketListener.java:65).
        if (connection != null && connection.hasChannel(SetAbilityScoresPayload.TYPE)) {
            PacketDistributor.sendToServer(new SetAbilityScoresPayload(draft.method(), draft.scores())); // PacketDistributor.java:38
        }
        draft = null; // the server answers with a fresh SheetViewPayload either way
        requestRebuild();
    }

    /**
     * Button callbacks must not rebuild the widgets themselves: ContainerEventHandler.mouseClicked
     * (ContainerEventHandler.java:52-53) focuses the clicked widget after its callback returns, so a removed button
     * would keep focus and Enter/Space would fire it again. Rebuild on the next tick instead.
     */
    private void requestRebuild() { needsRebuild = true; }

    @Override
    public void tick() {
        if (needsRebuild) {
            needsRebuild = false;
            rebuildWidgets();
        }
        int v = SyncedSheetState.version();
        if (v == seenVersion) return;
        seenVersion = v;
        SheetViewPayload p = sheet();
        // Rebuild only when something the widgets depend on changed, so HP/held-item updates keep the draft and focus.
        if (loaded(p) != builtLoaded || !p.scores().equals(builtScores) || p.canEdit() != builtCanEdit) {
            rebuildWidgets(); // Screen.java:350; init() drops the draft if editing is no longer allowed
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // The sheet key closes the sheet again (KeyMapping.matches, KeyMapping.java:182).
        if (SheetKeyBindings.OPEN_SHEET.matches(keyCode, scanCode)) {
            onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    /** Don't pause singleplayer (Screen.java:421 defaults to true): the server must stay free to answer. */
    @Override
    public boolean isPauseScreen() { return false; }

    // ---- drawing ----

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // Background (blur, Screen.java:377-384) and widgets first; all text afterwards so it isn't blurred.
        super.render(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(font, title, width / 2, top, CommonColors.WHITE);

        SheetViewPayload p = sheet();
        if (!loaded(p)) {
            g.drawCenteredString(font, Component.translatable("ewd20.sheet.loading"), width / 2, height / 2 - 4,
                CommonColors.LIGHT_GRAY);
            return;
        }
        renderAbilities(g, p);
        renderStats(g, p);
    }

    private void renderAbilities(GuiGraphics g, SheetViewPayload p) {
        g.drawString(font, Component.translatable("ewd20.sheet.abilities"), left, top + 14, HEADER_COLOR);
        for (int i = 0; i < 6; i++) {
            int y = abilityRowY(i) + 2;
            int score = draft != null ? draft.score(i) : p.scores().get(i);
            drawClipped(g, Component.translatable("ewd20.ability." + ABILITY_KEYS[i]), left, y, NAME_W - 2,
                CommonColors.WHITE);
            String s = Integer.toString(score);
            g.drawString(font, s, left + SCORE_CENTER_X - font.width(s) / 2, y, CommonColors.WHITE);
            // Modifier = floor((score - 10) / 2) (display only; same formula as AbilityScores.modifierFor).
            g.drawString(font, signed(Math.floorDiv(score - 10, 2)), left + MOD_X, y, CommonColors.LIGHT_GRAY);
        }

        int statusY = controlsY() + 22;
        if (draft != null) {
            Component status;
            int color;
            if (draft.method() == Method.POINT_BUY) {
                int leftPts = draft.pointsLeft();
                status = Component.translatable("ewd20.sheet.points_left", leftPts);
                color = leftPts < 0 ? CommonColors.SOFT_RED : CommonColors.WHITE;
            } else {
                List<Integer> unused = draft.unusedArrayValues();
                if (unused.isEmpty()) {
                    status = Component.translatable("ewd20.sheet.array_ok");
                    color = CommonColors.LIGHT_GRAY;
                } else {
                    status = Component.translatable("ewd20.sheet.array_unused",
                        unused.stream().map(String::valueOf).collect(Collectors.joining(", ")));
                    color = CommonColors.SOFT_RED;
                }
            }
            drawClipped(g, status, left, statusY, LEFT_W, color);
        } else if (!p.canEdit()) {
            drawClipped(g, Component.translatable("ewd20.sheet.read_only"), left, statusY, LEFT_W, CommonColors.SOFT_RED);
        } else if (!p.chosen()) {
            drawClipped(g, Component.translatable("ewd20.sheet.defaults_hint"), left, statusY, LEFT_W,
                CommonColors.LIGHT_GRAY);
        }
    }

    private void renderStats(GuiGraphics g, SheetViewPayload p) {
        int y = top + 14;
        y = line(g, Component.translatable("ewd20.sheet.level", p.level()), y, CommonColors.WHITE);
        y = line(g, Component.translatable("ewd20.sheet.proficiency_bonus", signed(p.proficiencyBonus())), y,
            CommonColors.WHITE);
        y = line(g, Component.translatable("ewd20.sheet.armor_class", p.armorClass()), y, CommonColors.WHITE);
        if (!p.armorText().getString().isEmpty()) {
            drawClipped(g, p.armorText(), rightX + 8, y, rightW - 8, CommonColors.LIGHT_GRAY);
            y += LINE_H;
        }
        y = line(g, Component.translatable("ewd20.sheet.speed", p.speedFeet()), y, CommonColors.WHITE);
        y = line(g, Component.translatable("ewd20.sheet.hit_points", p.hp(), p.maxHp()), y, CommonColors.WHITE);
        y = line(g, Component.translatable("ewd20.sheet.initiative", signed(p.initiativeBonus())), y, CommonColors.WHITE);

        y += 4;
        y = line(g, Component.translatable("ewd20.sheet.attacks"), y, HEADER_COLOR);
        if (p.attacks().isEmpty()) {
            line(g, Component.translatable("ewd20.sheet.no_attacks"), y, CommonColors.LIGHT_GRAY);
            return;
        }
        for (SheetViewPayload.AttackLine a : p.attacks()) {
            Component type = Component.translatableWithFallback("ewd20.damage_type." + a.damageType(), a.damageType());
            Component detail = Component.translatable(a.ranged() ? "ewd20.sheet.attack_detail_ranged"
                : "ewd20.sheet.attack_detail", signed(a.attackBonus()), a.damageText(), type);
            if (y + LINE_H > height) break;
            int detailW = font.width(detail);
            if (font.width(a.name()) + 6 + detailW <= rightW) {
                g.drawString(font, a.name(), rightX, y, CommonColors.WHITE);
                g.drawString(font, detail, rightX + rightW - detailW, y, CommonColors.LIGHT_GRAY);
            } else { // too long for one line: name, then the detail indented below
                drawClipped(g, a.name(), rightX, y, rightW, CommonColors.WHITE);
                y += LINE_H;
                if (y + LINE_H > height) break;
                drawClipped(g, detail, rightX + 8, y, rightW - 8, CommonColors.LIGHT_GRAY);
            }
            y += LINE_H;
        }
    }

    private int line(GuiGraphics g, Component text, int y, int color) {
        drawClipped(g, text, rightX, y, rightW, color);
        return y + LINE_H;
    }

    /** Draws {@code text}, cut with "..." to {@code maxW} pixels (Font.substrByWidth, Font.java:312). */
    private void drawClipped(GuiGraphics g, Component text, int x, int y, int maxW, int color) {
        if (font.width(text) <= maxW) {
            g.drawString(font, text, x, y, color);
            return;
        }
        FormattedText cut = FormattedText.composite(font.substrByWidth(text, Math.max(0, maxW - font.width("..."))),
            FormattedText.of("..."));
        g.drawString(font, Language.getInstance().getVisualOrder(cut), x, y, color); // GuiGraphics.java:507
    }

    private static String signed(int n) { return n >= 0 ? "+" + n : Integer.toString(n); }
}
