package com.example.gateguardian;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Spada infuocata: incendia i nemici e col tasto destro cala un pilastro di luce. */
public class FlamingSwordItem extends SwordItem {
    public FlamingSwordItem() {
        super(Tiers.NETHERITE, 9, -2.3F,
                new Item.Properties().fireResistant().rarity(Rarity.EPIC));
    }

    @Override
    public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        target.setSecondsOnFire(10);
        return super.hurtEnemy(stack, target, attacker);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player,
                                                InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        HitResult hit = player.pick(28, 1F, false);
        if (hit.getType() == HitResult.Type.MISS) return InteractionResultHolder.pass(stack);
        if (!level.isClientSide) {
            Vec3 pos = hit.getLocation();
            HolyPillarEntity.spawn(level, player, pos.x, pos.y, pos.z, 14, 3.2F, 18F);
            stack.hurtAndBreak(2, player, p -> p.broadcastBreakEvent(hand));
        }
        player.getCooldowns().addCooldown(this, 80);
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }
}
