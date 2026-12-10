package dev.abysscore.world;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/** A thin, walk-through carpet of fallen autumn leaves. */
@EventBusSubscriber(modid="abyss_core",bus=EventBusSubscriber.Bus.MOD)
public final class WoodlandBlocks {
    private static Block litter;
    private static Block larch;
    private static Block ivoryBlossoms;

    private WoodlandBlocks(){}

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(Registries.BLOCK,ResourceLocation.fromNamespaceAndPath("abyss_core","autumn_litter"),
                ()->litter=new CarpetBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_ORANGE)
                        .noCollission().noOcclusion().instabreak().sound(SoundType.GRASS)));
        event.register(Registries.BLOCK,ResourceLocation.fromNamespaceAndPath("abyss_core","larch_needles"),
                ()->larch=new LeavesBlock(BlockBehaviour.Properties.ofFullCopy(net.minecraft.world.level.block.Blocks.SPRUCE_LEAVES)
                        .mapColor(MapColor.COLOR_ORANGE)));
        var blossoms = ResourceLocation.fromNamespaceAndPath("abyss_core", "ivory_blossoms");
        event.register(Registries.BLOCK, blossoms,
                () -> ivoryBlossoms = new LeavesBlock(BlockBehaviour.Properties.ofFullCopy(
                        net.minecraft.world.level.block.Blocks.CHERRY_LEAVES).mapColor(MapColor.SNOW)));
        event.register(Registries.ITEM, blossoms, () -> new BlockItem(ivoryBlossoms, new Item.Properties()));
    }

    static BlockState larchNeedles(){return larch.defaultBlockState().setValue(LeavesBlock.PERSISTENT,true);}
    static BlockState ivoryBlossoms(){return ivoryBlossoms.defaultBlockState().setValue(LeavesBlock.PERSISTENT,true);}
    static BlockState autumnLitter(){return litter.defaultBlockState();}
}
