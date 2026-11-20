package com.mctutor.client.screen;

import com.mctutor.client.engine.EngineConfig;
import com.mctutor.client.settings.ClientSettings;
import com.mctutor.client.voice.VoiceInput;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * MCTutor settings, opened with the settings key or {@code /mctutor config}. Three pages:
 * <ul>
 *   <li>LLM: API key (masked), base URL, model, timeout; written to {@code config/mctutor.properties}</li>
 *   <li>Companion: name, skin and model; saved locally and applied to your companion through
 *       {@code /companion rename} and {@code /companion skin}</li>
 *   <li>Voice: push-to-talk, speech-to-text endpoint, key, model and language, and whether a
 *       transcript is chat or a direct instruction</li>
 * </ul>
 */
public final class CompanionSettingsScreen extends Screen
{
    private enum Page { LLM, COMPANION, VOICE }

    private static final int FIELD_WIDTH = 220;

    private final Screen parent;
    private Page page = Page.LLM;
    private EngineConfig engine;
    private ClientSettings settings;
    private final List<Label> labels = new ArrayList<>();
    private String status = "";

    private EditBox apiKey;
    private EditBox baseUrl;
    private EditBox model;
    private EditBox timeout;
    private EditBox name;
    private EditBox skin;
    private boolean slim;
    private boolean voiceEnabled;
    private String route;
    private EditBox sttUrl;
    private EditBox sttKey;
    private EditBox sttModel;
    private EditBox sttLanguage;
    private EditBox maxSeconds;
    private EditBox whisperExe;
    private EditBox whisperModel;
    private String engineChoice;

    private record Label(String text, int x, int y)
    {
    }

    public CompanionSettingsScreen(Screen parent)
    {
        super(Component.literal("MCTutor settings"));
        this.parent = parent;
        this.engine = EngineConfig.load();
        this.settings = ClientSettings.load(clientSettingsPath());
        this.slim = settings.slim();
        this.voiceEnabled = settings.voiceEnabled();
        this.route = settings.voiceRoute();
        this.engineChoice = settings.sttEngine();
    }

    public static Path clientSettingsPath()
    {
        return FMLPaths.CONFIGDIR.get().resolve(ClientSettings.FILE_NAME);
    }

    @Override
    protected void init()
    {
        clearWidgets();
        labels.clear();
        int center = width / 2;
        int tabWidth = 90;
        int tabX = center - (tabWidth * 3 + 8) / 2;
        for (Page p : Page.values())
        {
            Button tab = Button.builder(Component.literal(p == Page.LLM ? "LLM" : p == Page.COMPANION ? "Companion" : "Voice"),
                    b -> switchTo(p)).bounds(tabX, 28, tabWidth, 20).build();
            tab.active = p != page;
            addRenderableWidget(tab);
            tabX += tabWidth + 4;
        }
        int x = center - FIELD_WIDTH / 2 + 40;
        int y = 60;
        switch (page)
        {
            case LLM ->
            {
                apiKey = field("API key", x, y, keep(apiKey, engine.apiKey().orElse("")), true);
                baseUrl = field("Base URL", x, y += 26, keep(baseUrl, engine.baseUrl()), false);
                model = field("Model", x, y += 26, keep(model, engine.model()), false);
                timeout = field("Timeout (s)", x, y += 26, keep(timeout, Long.toString(engine.timeout().toSeconds())), false);
            }
            case COMPANION ->
            {
                name = field("Name", x, y, keep(name, settings.companionName()), false);
                skin = field("Skin", x, y += 26, keep(skin, settings.skin()), false);
                addRenderableWidget(CycleButton.<String>builder(Component::literal)
                        .withValues(ClientSettings.PRESET_SKINS).withInitialValue(ClientSettings.PRESET_SKINS.contains(skin.getValue())
                                ? skin.getValue() : "steve")
                        .create(x, y += 26, FIELD_WIDTH / 2 - 2, 20, Component.literal("Preset"), (b, v) -> skin.setValue(v)));
                addRenderableWidget(CycleButton.onOffBuilder(slim).create(x + FIELD_WIDTH / 2 + 2, y, FIELD_WIDTH / 2 - 2, 20,
                        Component.literal("Slim arms"), (b, v) -> slim = v));
                labels.add(new Label("Skin: a preset, file:<name> (config/mctutor/skins/<name>.png) or player:<Name>", center - 150, y + 28));
            }
            case VOICE ->
            {
                addRenderableWidget(CycleButton.onOffBuilder(voiceEnabled).create(x, y, FIELD_WIDTH / 2 - 2, 20,
                        Component.literal("Push-to-talk"), (b, v) -> voiceEnabled = v));
                addRenderableWidget(CycleButton.<String>builder(v -> Component.literal(v.equals("chat") ? "chat" : "instruction"))
                        .withValues("chat", "command").withInitialValue(route)
                        .create(x + FIELD_WIDTH / 2 + 2, y, FIELD_WIDTH / 2 - 2, 20, Component.literal("Send as"), (b, v) -> route = v));
                addRenderableWidget(CycleButton.<String>builder(v -> Component.literal(v.equals("local") ? "local (whisper.cpp)" : "API"))
                        .withValues("local", "api").withInitialValue(engineChoice)
                        .create(x, y += 26, FIELD_WIDTH, 20, Component.literal("Speech-to-text"), (b, v) ->
                        {
                            capture();
                            engineChoice = v;
                            init();
                        }));
                if (engineChoice.equals("local"))
                {
                    whisperExe = field("whisper.cpp", x, y += 26, keep(whisperExe, settings.whisperExe()), false);
                    whisperModel = field("Model file", x, y += 26, keep(whisperModel, settings.whisperModel()), false);
                }
                else
                {
                    sttUrl = field("STT URL", x, y += 26, keep(sttUrl, settings.sttBaseUrl()), false);
                    sttKey = field("STT key", x, y += 26, keep(sttKey, settings.sttApiKey()), true);
                    sttModel = field("STT model", x, y += 26, keep(sttModel, settings.sttModel()), false);
                }
                sttLanguage = field("Language", x, y += 26, keep(sttLanguage, settings.sttLanguage()), false);
                maxSeconds = field("Max seconds", x, y += 26, keep(maxSeconds, Integer.toString(settings.maxRecordSeconds())), false);
                String ready = !engineChoice.equals("local") ? ""
                        : VoiceInput.localWhisper(buildSettings()).problems().isEmpty() ? " whisper.cpp ready."
                        : " whisper.cpp or model missing: run scripts/setup-whisper.ps1.";
                labels.add(new Label("Hold the push-to-talk key (Controls > MCTutor) to speak. "
                        + (VoiceInput.microphoneAvailable() ? "Microphone found." : "No microphone found.") + ready, center - 170, y + 28));
                labels.add(new Label("Paths are relative to the config folder. Language empty = auto-detect.", center - 170, y + 40));
            }
        }
        addRenderableWidget(Button.builder(Component.literal("Save"), b -> save()).bounds(center - 104, height - 36, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> onClose()).bounds(center + 4, height - 36, 100, 20).build());
    }

    private static String keep(EditBox existing, String fallback)
    {
        return existing != null ? existing.getValue() : fallback;
    }

    private EditBox field(String label, int x, int y, String value, boolean secret)
    {
        EditBox box = new EditBox(font, x, y, FIELD_WIDTH, 20, Component.literal(label));
        box.setMaxLength(256);
        box.setValue(value);
        if (secret)
        {
            box.setFormatter((text, start) -> FormattedCharSequence.forward("*".repeat(text.length()), Style.EMPTY));
        }
        addRenderableWidget(box);
        labels.add(new Label(label, x - 6 - font.width(label), y + 6));
        return box;
    }

    private void switchTo(Page next)
    {
        capture();
        page = next;
        init();
    }

    /** Keeps edits from the current page when switching pages. */
    private void capture()
    {
        if (page == Page.LLM && apiKey != null)
        {
            engine = buildEngine();
        }
        else if (page == Page.COMPANION && name != null || page == Page.VOICE && sttLanguage != null)
        {
            settings = buildSettings();
        }
        apiKey = baseUrl = model = timeout = name = skin = sttUrl = sttKey = sttModel = sttLanguage = maxSeconds = null;
        whisperExe = whisperModel = null;
    }

    private EngineConfig buildEngine()
    {
        long seconds;
        try
        {
            seconds = Math.max(1, Long.parseLong(timeout.getValue().trim()));
        }
        catch (NumberFormatException error)
        {
            seconds = engine.timeout().toSeconds();
        }
        return new EngineConfig(apiKey.getValue().trim(), baseUrl.getValue().trim().isEmpty() ? engine.baseUrl() : baseUrl.getValue().trim(),
                model.getValue().trim().isEmpty() ? engine.model() : model.getValue().trim(), Duration.ofSeconds(seconds));
    }

    private ClientSettings buildSettings()
    {
        String n = name != null ? name.getValue() : settings.companionName();
        String s = skin != null ? skin.getValue().trim() : settings.skin();
        int max = settings.maxRecordSeconds();
        if (maxSeconds != null)
        {
            try
            {
                max = Integer.parseInt(maxSeconds.getValue().trim());
            }
            catch (NumberFormatException ignored)
            {
                // keep the previous value
            }
        }
        return new ClientSettings(n, s, slim, voiceEnabled,
                sttUrl != null ? sttUrl.getValue() : settings.sttBaseUrl(), sttKey != null ? sttKey.getValue() : settings.sttApiKey(),
                sttModel != null ? sttModel.getValue() : settings.sttModel(), sttLanguage != null ? sttLanguage.getValue() : settings.sttLanguage(),
                route, max, engineChoice,
                whisperExe != null ? whisperExe.getValue() : settings.whisperExe(),
                whisperModel != null ? whisperModel.getValue() : settings.whisperModel());
    }

    private void save()
    {
        ClientSettings before = ClientSettings.load(clientSettingsPath());
        capture();
        try
        {
            engine.save();
            settings.save(clientSettingsPath());
        }
        catch (IOException error)
        {
            status = "Could not save: " + error.getMessage();
            init();
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.getConnection() != null)
        {
            if (!settings.companionName().isEmpty() && !settings.companionName().equals(before.companionName()))
            {
                mc.getConnection().sendCommand("companion rename " + settings.companionName());
            }
            if (!settings.skin().equals(before.skin()) || settings.slim() != before.slim())
            {
                mc.getConnection().sendCommand("companion skin \"" + settings.skin() + "\" " + settings.slim());
            }
        }
        if (!settings.skin().equals(before.skin()) && settings.skin().startsWith("file:"))
        {
            mc.execute(com.mctutor.client.render.SkinResolver::forgetFiles);
        }
        onClose();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick)
    {
        renderBackground(graphics);
        graphics.drawCenteredString(font, title, width / 2, 10, 0xFFFFFF);
        for (Label label : labels)
        {
            graphics.drawString(font, label.text(), label.x(), label.y(), 0xA0A0A0);
        }
        if (!status.isEmpty())
        {
            graphics.drawCenteredString(font, status, width / 2, height - 52, 0xFF6060);
        }
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void onClose()
    {
        Minecraft.getInstance().setScreen(parent);
    }
}
