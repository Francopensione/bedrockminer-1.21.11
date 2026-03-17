package net.franco_pensione.bedrockminer.mixin;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.s2c.play.BlockBreakingProgressS2CPacket;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerPlayerEntity.class)
public class BedrockMinerMixin {

    @Unique private int miningTicks = 0;
    @Unique private BlockPos lastPos = null;

    @Inject(method = "tick", at = @At("HEAD"))
    private void breakBedrock(CallbackInfo ci) {

        ServerPlayerEntity player = (ServerPlayerEntity)(Object)this;
        ServerWorld world = (ServerWorld) player.getEntityWorld();
        ItemStack stack = player.getMainHandStack();

        if (!stack.isOf(Items.NETHERITE_PICKAXE)) {
            reset(world);
            return;
        }

        if (!player.handSwinging) {
            reset(world);
            return;
        }

        HitResult hit = player.raycast(5.0, 0.0f, false);

        if (hit.getType() != HitResult.Type.BLOCK) {
            reset(world);
            return;
        }

        BlockPos pos = ((BlockHitResult) hit).getBlockPos();
        BlockState state = world.getBlockState(pos);

        if (!state.isOf(Blocks.BEDROCK)) {
            reset(world);
            return;
        }

        if (lastPos == null || !lastPos.equals(pos)) {
            miningTicks = 0;
            lastPos = pos;
        }

        miningTicks++;

        int efficiency = getEfficiencyLevel(stack);

        int requiredTicks = switch (efficiency) {
            case 1 -> 980;
            case 2 -> 760;
            case 3 -> 560;
            case 4 -> 400;
            case 5 -> 300;
            default -> 1200;
        };

        // 🔥 HASTE (SCAVO VELOCE)
        if (player.hasStatusEffect(StatusEffects.HASTE)) {
            int level = player.getStatusEffect(StatusEffects.HASTE).getAmplifier() + 1;
            float multiplier = 1.0f + (0.2f * level);
            requiredTicks = (int)(requiredTicks / multiplier);
        }

        int progress = (int)((miningTicks / (float)requiredTicks) * 9);
        if (progress > 9) progress = 9;

        int breakId = pos.hashCode();

        for (ServerPlayerEntity p : world.getPlayers()) {
            p.networkHandler.sendPacket(
                    new BlockBreakingProgressS2CPacket(breakId, pos, progress)
            );
        }

        if (miningTicks >= requiredTicks) {

            // consumo durabilità
            stack.damage(1, player, player.getActiveHand());

            world.breakBlock(pos, true, player);
            reset(world);
        }
    }

    @Unique
    private void reset(ServerWorld world) {
        if (lastPos != null) {
            int breakId = lastPos.hashCode();

            for (ServerPlayerEntity p : world.getPlayers()) {
                p.networkHandler.sendPacket(
                        new BlockBreakingProgressS2CPacket(breakId, lastPos, -1)
                );
            }
        }
        miningTicks = 0;
        lastPos = null;
    }

    @Unique
    private int getEfficiencyLevel(ItemStack stack) {
        int level = 0;

        for (var entry : stack.getEnchantments().getEnchantments()) {
            String id = entry.getKey().get().getValue().toString();

            if (id.contains("efficiency")) {
                level = stack.getEnchantments().getLevel(entry);
            }
        }

        return level;
    }
}