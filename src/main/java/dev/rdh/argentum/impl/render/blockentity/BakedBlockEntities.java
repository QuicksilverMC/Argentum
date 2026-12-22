package dev.rdh.argentum.impl.render.blockentity;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import dev.rdh.argentum.impl.Argentum;
import dev.rdh.argentum.impl.ext.HttpTextureExtension;
import dev.rdh.argentum.impl.ext.SignBlockEntityExtension;
import dev.rdh.argentum.impl.ext.SkullBlockEntityExtension;
import dev.rdh.argentum.impl.render.terrain.ArgentumWorldRenderer;

import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.SignBlockEntity;
import net.minecraft.block.entity.SkullBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.TextRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRenderDispatcher;
import net.minecraft.client.render.block.entity.SkullRenderer;
import net.minecraft.client.render.model.block.entity.SkullModel;
import net.minecraft.client.render.texture.HttpTexture;
import net.minecraft.client.render.texture.SimpleTexture;
import net.minecraft.client.render.texture.Texture;
import net.minecraft.client.render.texture.TextureAtlas;
import net.minecraft.client.render.texture.TextureAtlasSprite;
import net.minecraft.client.render.texture.TextureUtil;
import net.minecraft.client.resource.skin.DefaultSkinUtils;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.resource.Identifier;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class BakedBlockEntities {
    static final String CHEST = "entity/chest/normal";
    static final String TRAPPED_CHEST = "entity/chest/trapped";
    static final String CHRISTMAS_CHEST = "entity/chest/christmas";
    static final String ENDER_CHEST = "entity/chest/ender";
    static final String DOUBLE_CHEST = "entity/chest/normal_double";
    static final String TRAPPED_DOUBLE_CHEST = "entity/chest/trapped_double";
    static final String CHRISTMAS_DOUBLE_CHEST = "entity/chest/christmas_double";
    static final String SKELETON_SKULL = "entity/skeleton/skeleton";
    static final String WITHER_SKULL = "entity/skeleton/wither_skeleton";
    static final String ZOMBIE_SKULL = "entity/zombie/zombie";
    static final String CREEPER_SKULL = "entity/creeper/creeper";
    static final String SIGN = "entity/sign";
    static final String BANNER = "entity/banner_base";
    static final String PLAYER_HEADS = "argentum:entity/player_heads";
    static final String FONT_PAGES = "argentum:entity/font_pages";
    static final String WHITE = "argentum:entity/white";
    private static final int SKIN_WIDTH = 64;
    private static final int HEAD_HEIGHT = 16;
    static final float HEAD_V = (float)HEAD_HEIGHT / SKIN_WIDTH;
    private static final int FONT_PAGE_SIZE = 256;
    private static final int MAP_SIZE = 128;
    public static final int MAP_PAGE_SIZE = 1024;
    public static final int MAX_MAP_PAGES = 16;
    private static final List<String> TEXTURES = List.of(
            CHEST, TRAPPED_CHEST, CHRISTMAS_CHEST, ENDER_CHEST, DOUBLE_CHEST, TRAPPED_DOUBLE_CHEST, CHRISTMAS_DOUBLE_CHEST,
            SKELETON_SKULL, WITHER_SKULL, ZOMBIE_SKULL, CREEPER_SKULL, SIGN, BANNER
    );
    // read by the render thread and the chunk builder threads
    private static final Map<String, Identifier> SKINS = new ConcurrentHashMap<>();

    private BakedBlockEntities() {
    }

    public static boolean enabled() {
        return Argentum.CONFIG.bakeBlockEntities;
    }

    public static void registerSprites(Map<String, TextureAtlasSprite> sprites) {
        for (String texture : TEXTURES) {
            String name = new Identifier(texture).toString();
            sprites.put(name, new EntityTextureSprite(name));
        }
        String font = fontSprite();
        if (font != null) sprites.put(font, new EntityTextureSprite(font));
    }

    public static Map<String, Region> findRegions(TextureAtlas atlas) {
        Map<String, Region> regions = new HashMap<>();
        for (String texture : TEXTURES) {
            TextureAtlasSprite sprite = atlas.getSprite(new Identifier(texture).toString());
            if (sprite instanceof EntityTextureSprite) {
                regions.put(texture, Region.of(sprite));
            }
        }
        String font = fontSprite();
        if (font != null && atlas.getSprite(font) instanceof EntityTextureSprite sprite) {
            regions.put(font, Region.of(sprite));
        }
        if (atlas.getSprite(WHITE) instanceof EntityTextureSprite sprite) {
            regions.put(WHITE, Region.of(sprite));
        }
        return Map.copyOf(regions);
    }

    private static boolean isBaked(String texture) {
        ArgentumWorldRenderer renderer = ArgentumWorldRenderer.instanceNullable();
        return renderer != null && renderer.isRenderingBlockEntities() && enabled()
                && Minecraft.getInstance().getBlocksAtlas().argentum$getEntityTextureRegion(texture) != null;
    }

    public static boolean bakesSigns() {
        return isBaked(SIGN);
    }

    public static boolean bakesBanners() {
        return isBaked(BANNER);
    }

    public static boolean isOpen(float animationProgress, float lastAnimationProgress, int viewerCount) {
        return viewerCount > 0 || animationProgress > 0.0F || lastAnimationProgress > 0.0F;
    }

    public static boolean hasText(SignBlockEntity sign) {
        for (Text line : sign.lines) {
            if (line != null && !line.getString().isEmpty()) return true;
        }
        return false;
    }

    public static void prepare(List<BlockEntity> blockEntities) {
        if (!enabled()) return;
        TextureAtlas atlas = Minecraft.getInstance().getBlocksAtlas();
        for (BlockEntity blockEntity : blockEntities) {
            if (blockEntity instanceof SkullBlockEntity skull) {
                prepareSkull(atlas, skull);
            } else if (blockEntity instanceof SignBlockEntity sign) {
                prepareText(atlas, sign);
            }
        }
    }

    private static void prepareSkull(TextureAtlas atlas, SkullBlockEntity skull) {
        SkullBlockEntityExtension state = (SkullBlockEntityExtension)skull;
        boolean waiting = state.argentum$isWaitingForGeometry();
        if (skull.getType() != 3 && !waiting) return;
        Identifier texture = skullTexture(skull);
        if (skull.getType() == 3) {
            SlotSheet heads = atlas.argentum$getPlayerHeads();
            SlotSheet.Entry entry = heads == null ? null : heads.upload(texture);
            if (entry != null && state.argentum$getBakedHead() != entry) {
                state.argentum$setBakedHead(entry);
                rebuild(skull.getWorld(), skull.getPos());
                return;
            }
        }
        if (waiting
                && (Object)BlockEntityRenderDispatcher.INSTANCE.getRenderer(skull) instanceof SkullRenderer renderer
                && renderer.getClass() == SkullRenderer.class
                && BlockEntityBaker.customGeometry(skullModel(renderer, skull.getType()), texture) != null) {
            state.argentum$setWaitingForGeometry(false);
            rebuild(skull.getWorld(), skull.getPos());
        }
    }

    private static void prepareText(TextureAtlas atlas, SignBlockEntity sign) {
        String font = fontSprite();
        Region region = font == null ? null : atlas.argentum$getEntityTextureRegion(font);
        SignBlockEntityExtension state = (SignBlockEntityExtension)sign;
        TextRenderer textRenderer = Minecraft.getInstance().textRenderer;
        SignText text = state.argentum$getBakedText();
        if (text != null && text.current(sign.lines, region, textRenderer)) return;
        text = SignText.of(sign, textRenderer, font, region, atlas.argentum$getEntityTextureRegion(WHITE), atlas.argentum$getFontPages());
        state.argentum$setBakedText(text);
        if (text.bakeable()) rebuild(sign.getWorld(), sign.getPos());
    }

    static String fontSprite() {
        TextRenderer textRenderer = Minecraft.getInstance().textRenderer;
        if (textRenderer == null) return null;
        Identifier location = textRenderer.argentum$getFontLocation();
        return location.getPath().endsWith(".png") ? location.toString() : null;
    }

    public static List<TextureAtlasSprite> slotSheets(int mipLevels) {
        return List.of(EntityTextureSprite.blank(PLAYER_HEADS, 512, 256, mipLevels),
                EntityTextureSprite.blank(FONT_PAGES, 1024, 512, mipLevels),
                EntityTextureSprite.filled(WHITE, 16, 16, mipLevels, 0xFFFFFFFF));
    }

    public static SlotSheet playerHeads(TextureAtlas atlas, int mipLevels) {
        return SlotSheet.of(atlas, PLAYER_HEADS, mipLevels, SKIN_WIDTH, HEAD_HEIGHT, SKIN_WIDTH, BakedBlockEntities::headPixels);
    }

    public static SlotSheet fontPages(TextureAtlas atlas, int mipLevels) {
        return SlotSheet.of(atlas, FONT_PAGES, mipLevels, FONT_PAGE_SIZE, FONT_PAGE_SIZE, FONT_PAGE_SIZE, BakedBlockEntities::fontPagePixels);
    }

    public static SlotSheet maps() {
        return SlotSheet.paged(MAP_PAGE_SIZE, MAP_PAGE_SIZE, MAX_MAP_PAGES, MAP_SIZE, MAP_SIZE, MAP_SIZE,
                BakedItemFrames::mapPixels);
    }

    public static void clearSlotSheets() {
        SKINS.clear();
        TextureAtlas atlas = Minecraft.getInstance().getBlocksAtlas();
        for (SlotSheet sheet : new SlotSheet[]{atlas.argentum$getPlayerHeads(), atlas.argentum$getFontPages(), atlas.argentum$getMaps()}) {
            if (sheet != null) sheet.clear();
        }
    }

    private static int[] headPixels(Identifier skin) throws IOException {
        Texture texture = Minecraft.getInstance().getTextureManager().get(skin);
        if (texture instanceof HttpTexture http) {
            int[] pixels = ((HttpTextureExtension)http).argentum$getHeadPixels();
            if (pixels != null && pixels.length == 0) throw new IOException("Unsupported skin size for " + skin);
            return pixels;
        }
        if (!(texture instanceof SimpleTexture)) return null;
        int[] pixels = headPixels(TextureUtil.readImage(Minecraft.getInstance().getResourceManager().getResource(skin).asStream()));
        if (pixels == null) throw new IOException("Unsupported skin size for " + skin);
        return pixels;
    }

    public static int[] headPixels(BufferedImage image) {
        if (image == null || image.getWidth() != SKIN_WIDTH || image.getHeight() < HEAD_HEIGHT) return null;
        int[] pixels = new int[SKIN_WIDTH * HEAD_HEIGHT];
        image.getRGB(0, 0, SKIN_WIDTH, HEAD_HEIGHT, pixels, 0, SKIN_WIDTH);
        return pixels;
    }

    private static int[] fontPagePixels(Identifier page) throws IOException {
        BufferedImage image = TextureUtil.readImage(Minecraft.getInstance().getResourceManager().getResource(page).asStream());
        if (image == null || image.getWidth() > FONT_PAGE_SIZE || image.getHeight() > FONT_PAGE_SIZE) {
            throw new IOException("Unsupported font page size for " + page);
        }
        int[] pixels = new int[FONT_PAGE_SIZE * FONT_PAGE_SIZE];
        image.getRGB(0, 0, image.getWidth(), image.getHeight(), pixels, 0, FONT_PAGE_SIZE);
        return pixels;
    }

    static String skullSprite(int type) {
        return switch (type) {
            case 1 -> WITHER_SKULL;
            case 2 -> ZOMBIE_SKULL;
            case 4 -> CREEPER_SKULL;
            default -> SKELETON_SKULL;
        };
    }

    static Identifier skullTexture(SkullBlockEntity skull) {
        int type = skull.getType();
        return type == 3 ? skin(skull.getProfile()) : new Identifier("textures/" + skullSprite(type) + ".png");
    }

    static SkullModel skullModel(SkullRenderer renderer, int type) {
        return type == 2 || type == 3 ? renderer.humanoidModel : renderer.model;
    }

    static Identifier skin(GameProfile profile) {
        if (profile == null) return DefaultSkinUtils.getDefaultSkin();
        MinecraftProfileTexture skin = Minecraft.getInstance().getSkinManager().getTextures(profile).get(MinecraftProfileTexture.Type.SKIN);
        if (skin == null) return DefaultSkinUtils.getDefaultSkin(PlayerEntity.getUuid(profile));
        Identifier id = SKINS.get(skin.getUrl());
        return id != null ? id : SKINS.computeIfAbsent(skin.getUrl(), _ -> new Identifier("skins/" + skin.getHash()));
    }

    public static void rebuild(World world, BlockPos pos) {
        if (world != null && world.isClient && enabled()) {
            world.notifyBlockChanged(pos);
        }
    }

    public record Region(float u, float v, float width, float height, int[] texels, int texelWidth, int texelHeight) {
        static Region of(TextureAtlasSprite sprite) {
            float atlasWidth = atlasSize(sprite.getWidth(), sprite.getUMin(), sprite.getUMax());
            float atlasHeight = atlasSize(sprite.getHeight(), sprite.getVMin(), sprite.getVMax());
            return new Region(sprite.getX() / atlasWidth, sprite.getY() / atlasHeight,
                    sprite.getWidth() / atlasWidth, sprite.getHeight() / atlasHeight,
                    sprite.getFrameCount() > 0 ? sprite.getFrame(0)[0] : null, sprite.getWidth(), sprite.getHeight());
        }

        static float atlasSize(int spriteSize, float min, float max) {
            return Math.round((spriteSize - 0.02F) / (max - min));
        }
    }
}
