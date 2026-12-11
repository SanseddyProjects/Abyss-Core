package dev.abysscore.world;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.BambooSaplingBlock;
import net.minecraft.world.level.block.BambooStalkBlock;
import net.minecraft.world.level.block.BaseCoralPlantTypeBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.GrowingPlantBlock;
import net.minecraft.world.level.block.HangingRootsBlock;
import net.minecraft.world.level.block.MangrovePropaguleBlock;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.PinkPetalsBlock;
import net.minecraft.world.level.block.SeaPickleBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Evaluates generated cover against the assembled block volumes before publishing them. */
final class SurfaceSupport {
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final Direction[] FACES = Direction.values();
    // Longer than any generated stem, hanging root or climb in this preset.
    private static final int MAX_CHAIN = 96;

    @FunctionalInterface
    interface BlocksAt {
        BlockState get(int x, int y, int z);
    }

    static boolean dependent(BlockState state) {
        var block = state.getBlock();
        return block instanceof BushBlock || block instanceof SnowLayerBlock || block instanceof CarpetBlock
                || block instanceof SugarCaneBlock || block instanceof CactusBlock || block instanceof BambooStalkBlock
                || block instanceof BambooSaplingBlock || block instanceof GrowingPlantBlock || block instanceof VineBlock
                || block instanceof HangingRootsBlock || block instanceof MultifaceBlock || block instanceof PinkPetalsBlock
                || block instanceof SeaPickleBlock || block instanceof BaseCoralPlantTypeBlock
                || block instanceof CocoaBlock || block instanceof MangrovePropaguleBlock;
    }

    static BlockState validate(BlockState state, View view, BlockPos pos) {
        var block = state.getBlock();
        if (block instanceof VineBlock || block instanceof MultifaceBlock) {
            BlockState kept = state;
            boolean supported = false;
            for (var face : FACES) {
                var property = block instanceof VineBlock ? VineBlock.PROPERTY_BY_DIRECTION.get(face)
                        : MultifaceBlock.getFaceProperty(face);
                if (property == null || !state.hasProperty(property) || !state.getValue(property)) continue;
                var support = pos.relative(face);
                boolean attached = block instanceof VineBlock ? vineAttached(view, pos, face)
                        : MultifaceBlock.canAttachTo(view, face, support, view.getBlockState(support));
                if (attached) supported = true;
                else kept = kept.setValue(property, false);
            }
            return supported ? kept : replacement(state);
        }
        if (block instanceof DoublePlantBlock) {
            var half = state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF);
            var bottom = half == DoubleBlockHalf.LOWER ? pos : pos.below();
            var lower = view.getBlockState(bottom);
            var upper = view.getBlockState(bottom.above());
            if (!lower.is(block) || !upper.is(block)
                    || lower.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) != DoubleBlockHalf.LOWER
                    || upper.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) != DoubleBlockHalf.UPPER
                    || !lower.canSurvive(view, bottom) || !upper.canSurvive(view, bottom.above()))
                return replacement(state);
            return state;
        }
        if (block instanceof CarpetBlock && view.getBlockState(pos.below()).getCollisionShape(view, pos.below()).isEmpty())
            return replacement(state);
        Direction rootward = switch (block) {
            case GrowingPlantBlock ignored -> state.is(Blocks.KELP) || state.is(Blocks.KELP_PLANT)
                    || state.is(Blocks.TWISTING_VINES) || state.is(Blocks.TWISTING_VINES_PLANT)
                    ? Direction.DOWN : Direction.UP;
            case CactusBlock ignored -> Direction.DOWN;
            case SugarCaneBlock ignored -> Direction.DOWN;
            case BambooStalkBlock ignored -> Direction.DOWN;
            case SnowLayerBlock ignored -> Direction.DOWN;
            default -> null;
        };
        BlockPos at = pos;
        BlockState segment = state;
        for (int i = 0; i < MAX_CHAIN; i++) {
            if (!segment.canSurvive(view, at)) return replacement(state);
            if (rootward == null) return state;
            at = at.relative(rootward);
            var next = view.getBlockState(at);
            boolean samePlant = next.is(block) || block instanceof GrowingPlantBlock
                    && next.getBlock() instanceof GrowingPlantBlock && family(state) == family(next);
            if (!samePlant) return state;
            segment = next;
        }
        return replacement(state);
    }

    private static Block family(BlockState state) {
        if (state.is(Blocks.CAVE_VINES_PLANT)) return Blocks.CAVE_VINES;
        if (state.is(Blocks.KELP_PLANT)) return Blocks.KELP;
        if (state.is(Blocks.WEEPING_VINES_PLANT)) return Blocks.WEEPING_VINES;
        if (state.is(Blocks.TWISTING_VINES_PLANT)) return Blocks.TWISTING_VINES;
        return state.getBlock();
    }

    private static boolean vineAttached(View view, BlockPos start, Direction face) {
        BlockPos at = start;
        var property = VineBlock.getPropertyForFace(face);
        for (int i = 0; i < MAX_CHAIN; i++) {
            if (VineBlock.isAcceptableNeighbour(view, at.relative(face), face)) return true;
            if (face == Direction.UP) return false;
            at = at.above();
            var above = view.getBlockState(at);
            if (!above.is(Blocks.VINE) || !above.getValue(property)) return false;
        }
        return false;
    }

    static BlockState replacement(BlockState state) {
        return state.getFluidState().isEmpty() ? AIR : state.getFluidState().createLegacyBlock();
    }

    /**
     * The vanilla placement rules read block states through this view. The generated area has
     * no live chunks or propagated light yet. For mushrooms, use nearby overhead rock as shade.
     */
    record View(BlocksAt blocks, RegistryAccess registryAccess, Holder<Biome> biome) implements LevelReader {
        @Override public BlockState getBlockState(BlockPos p) { return blocks.get(p.getX(), p.getY(), p.getZ()); }
        @Override public FluidState getFluidState(BlockPos p) { return getBlockState(p).getFluidState(); }
        @Override public int getMaxLocalRawBrightness(BlockPos pos) { return getRawBrightness(pos, 0); }
        @Override public int getRawBrightness(BlockPos pos, int darken) {
            for (int i = 1; i <= 16; i++)
                if (blocks.get(pos.getX(), pos.getY() + i, pos.getZ()).isSolid()) return 8;
            return 15;
        }
        @Override public int getMinBuildHeight() { return MassifTerrain.FLOOR; }
        @Override public int getHeight() { return MassifTerrain.CEILING - MassifTerrain.FLOOR + 1; }
        @Override public int getSeaLevel() { return MassifTerrain.FLOOR; }
        @Override public boolean isClientSide() { return false; }
        @Override public int getSkyDarken() { return 0; }
        @Override public float getShade(Direction dir, boolean shade) { return 1; }
        @Override public BlockEntity getBlockEntity(BlockPos pos) { return null; }
        @Override public Holder<Biome> getUncachedNoiseBiome(int x, int y, int z) { return biome; }
        @Override public FeatureFlagSet enabledFeatures() { return FeatureFlags.DEFAULT_FLAGS; }
        @Override public List<VoxelShape> getEntityCollisions(net.minecraft.world.entity.Entity entity, AABB area) { return List.of(); }
        @Override public boolean hasChunk(int x, int z) { return false; }
        @Override public ChunkAccess getChunk(int x, int z, ChunkStatus status, boolean load) { throw new UnsupportedOperationException(); }
        @Override public int getHeight(Heightmap.Types type, int x, int z) { throw new UnsupportedOperationException(); }
        @Override public LevelLightEngine getLightEngine() { throw new UnsupportedOperationException(); }
        @Override public DimensionType dimensionType() { throw new UnsupportedOperationException(); }
        @Override public BiomeManager getBiomeManager() { throw new UnsupportedOperationException(); }
        @Override public WorldBorder getWorldBorder() { throw new UnsupportedOperationException(); }
    }
}
