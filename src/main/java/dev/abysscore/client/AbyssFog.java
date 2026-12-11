package dev.abysscore.client;

import com.mojang.blaze3d.shaders.FogShape;
import dev.abysscore.AbyssCore;
import dev.abysscore.AbyssPresetSync;
import io.github.pirut.chunks3.client.ClientCubeWorld;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.core.QuartPos;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FogType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ViewportEvent;

@EventBusSubscriber(modid = AbyssCore.ID, value = Dist.CLIENT)
public final class AbyssFog {
    private static ClientLevel lastLevel;
    private static boolean confirmed, cavernWorld;
    private static final boolean ENABLED = !Boolean.getBoolean("abyss.disableFog");
    private AbyssFog() {}

    public static boolean active(Camera camera) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != lastLevel) { lastLevel = level; confirmed = cavernWorld = false; }
        if (!ENABLED || level == null || !level.dimension().equals(Level.OVERWORLD)
                || camera.getFluidInCamera() != FogType.NONE) return false;
        if (camera.getEntity() instanceof LivingEntity entity &&
                (entity.hasEffect(MobEffects.BLINDNESS) || entity.hasEffect(MobEffects.DARKNESS))) return false;
        var connection=Minecraft.getInstance().getConnection();
        if (connection!=null && AbyssPresetSync.vanillaSummits(connection.getConnection())) {
            confirmed = cavernWorld = true;
        }
        if (!confirmed) {
            var cubes = ClientCubeWorld.current();
            if (cubes == null || cubes.client() != level || Minecraft.getInstance().player == null) return false;
            var at = Minecraft.getInstance().player.blockPosition();
            var biome = cubes.getNoiseBiome(QuartPos.fromBlock(at.getX()), QuartPos.fromBlock(at.getY()),
                    QuartPos.fromBlock(at.getZ()));
            // A cube can be missing on the first rendered frame or after a teleport.
            // Leave vanilla fog in place for this frame; retry once the biome or preset arrives.
            if (biome == null) return false;
            cavernWorld = biome.is(AbyssCore.CAVERN_BIOME) || AbyssCore.hasSummitBiomes(biome);
            confirmed = cavernWorld || biome.is(AbyssCore.DECOR_BIOME) || biome.is(AbyssCore.HIGHLAND_BIOME);
        }
        return confirmed;
    }

    private static float smooth(double a, double b, double x) {
        double t = Mth.clamp((x - a) / (b - a), 0.0, 1.0);
        return (float) (t*t*(3-2*t));
    }

    public static float caveDensity(Camera camera) {
        if (!cavernWorld || !active(camera)) return 0F;
        var pos=camera.getPosition();
        if (pos.y>=1085 || pos.y<=-1760) return 0F;
        var cubes=ClientCubeWorld.current();
        if (cubes==null) return 0F;
        int x=Mth.floor(pos.x),z=Mth.floor(pos.z);
        double roof=cubes.skyTop(x,z);
        float enclosure=smooth(13,86,roof-pos.y) * smooth(-1760,-1630,pos.y) * (1-smooth(990,1085,pos.y));
        return enclosure;
    }

    public static float cloudDensity(Camera camera) {
        if(!active(camera)) return 0F;
        double y=camera.getPosition().y;
        float entering=smooth(CloudBankRenderer.BOTTOM,CloudBankRenderer.BOTTOM+65F,y);
        float leaving=1F-smooth(CloudBankRenderer.TOP-70F,CloudBankRenderer.TOP,y);
        return Mth.clamp(entering*leaving,0F,1F);
    }

    public static boolean caveRoofMasksSky(Camera camera) {
        if (caveDensity(camera)<.98F)return false;
        var pos=camera.getPosition();
        var cubes=ClientCubeWorld.current();
        int x=Mth.floor(pos.x),z=Mth.floor(pos.z);
        // A deep gallery beneath a known roof must not show unloaded daylight.
        if (pos.y < -780) return true;
        int radius=176;
        for(int dz=-radius;dz<=radius;dz+=radius) for(int dx=-radius;dx<=radius;dx+=radius)
        {
            int roof=cubes.skyTop(x+dx,z+dz);
            if(roof!=Integer.MIN_VALUE && roof<pos.y+70) return false;
        }
        return true;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onFog(ViewportEvent.RenderFog event) {
        if (event.getMode() != FogRenderer.FogMode.FOG_TERRAIN || event.getType() != FogType.NONE) return;
        float cave = caveDensity(event.getCamera());
        float cloud = cloudDensity(event.getCamera());
        float end = event.getFarPlaneDistance(), near = event.getNearPlaneDistance();
        if ((cave <= 0F && cloud <= 0F) || end <= near + 1F) return;
        end = Mth.lerp(cave, end, Math.min(end, 620F));
        near = Mth.lerp(cave, near, Math.min(47F, near));
        end = Mth.lerp(cloud,end,Math.min(end,700F));
        near = Mth.lerp(cloud,near,145F);
        event.setNearPlaneDistance(Math.min(near, end));
        event.setFarPlaneDistance(end);
        event.setFogShape(FogShape.SPHERE);
        event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onColor(ViewportEvent.ComputeFogColor event) {
        float cloud = cloudDensity(event.getCamera());
        float cavern = caveDensity(event.getCamera());
        float r = event.getRed(), g = event.getGreen(), b = event.getBlue();
        if(cloud>0F) {
            r=Mth.lerp(cloud,r,.56F);
            g=Mth.lerp(cloud,g,.64F);
            b=Mth.lerp(cloud,b,.75F);
        }
        if (cavern <= 0F && cloud <= 0F) return;
        float light = Math.max(.035F, Math.max(r, Math.max(g, b)));
        event.setRed(Mth.lerp(cavern, r, light * .16F));
        event.setGreen(Mth.lerp(cavern, g, light * .19F));
        event.setBlue(Mth.lerp(cavern, b, light * .23F));
    }
}
