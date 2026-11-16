package com.mctutor.client.render;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.SkullBlockEntity;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Turns a companion skin id into a texture on the client: default skins from the game assets,
 * {@code file:<name>} from {@code config/mctutor/skins/<name>.png}, and {@code player:<Name>}
 * looked up asynchronously through the game's profile and skin services. Anything that cannot be
 * resolved (yet) draws as the default skin of the chosen model.
 */
public final class SkinResolver
{
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<String, ResourceLocation> RESOLVED = new ConcurrentHashMap<>();
    private static final Map<String, Boolean> PENDING = new ConcurrentHashMap<>();

    private SkinResolver()
    {
    }

    public static Path skinsDir()
    {
        return FMLPaths.CONFIGDIR.get().resolve("mctutor").resolve("skins");
    }

    public static ResourceLocation defaultSkin(String name, boolean slim)
    {
        return new ResourceLocation("minecraft", "textures/entity/player/" + (slim ? "slim/" : "wide/") + name + ".png");
    }

    public static ResourceLocation resolve(String skin, boolean slim)
    {
        if (skin.startsWith("file:"))
        {
            return RESOLVED.computeIfAbsent(skin, SkinResolver::loadFile);
        }
        if (skin.startsWith("player:"))
        {
            ResourceLocation done = RESOLVED.get(skin);
            if (done != null)
            {
                return done;
            }
            if (PENDING.putIfAbsent(skin, true) == null)
            {
                fetchPlayer(skin);
            }
            return defaultSkin("steve", slim);
        }
        return defaultSkin(skin, slim);
    }

    /** Drops loaded file skins so an edited PNG is read again. */
    public static void forgetFiles()
    {
        RESOLVED.keySet().removeIf(key -> key.startsWith("file:"));
    }

    private static ResourceLocation loadFile(String skin)
    {
        Path file = skinsDir().resolve(skin.substring("file:".length()) + ".png");
        try (InputStream in = Files.newInputStream(file))
        {
            NativeImage image = NativeImage.read(in);
            ResourceLocation id = new ResourceLocation("mctutor", "companion_skin/" + skin.substring(5).replaceAll("[^a-z0-9_.-]", "_"));
            Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(image));
            return id;
        }
        catch (Exception error)
        {
            LOGGER.warn("Companion skin {} not loaded from {}: {}", skin, file, error.toString());
            return defaultSkin("steve", false);
        }
    }

    private static void fetchPlayer(String skin)
    {
        String name = skin.substring("player:".length());
        SkullBlockEntity.updateGameprofile(new GameProfile(null, name), profile -> Minecraft.getInstance().execute(() ->
        {
            Map<MinecraftProfileTexture.Type, MinecraftProfileTexture> textures =
                    Minecraft.getInstance().getSkinManager().getInsecureSkinInformation(profile);
            MinecraftProfileTexture texture = textures.get(MinecraftProfileTexture.Type.SKIN);
            if (texture == null)
            {
                LOGGER.warn("No skin found for player {}", name);
                return;
            }
            RESOLVED.put(skin, Minecraft.getInstance().getSkinManager().registerTexture(texture, MinecraftProfileTexture.Type.SKIN));
        }));
    }
}
