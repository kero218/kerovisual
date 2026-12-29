package com.example.client.mixin;

import com.example.client.ExampleModClient;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.ClientClockManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
abstract class CameraKv {
	@ModifyVariable(method = "setRotation", at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 0)
	private float kv$yaw(float yaw) {
		return ExampleModClient.freeActive ? ExampleModClient.freeYaw : yaw;
	}

	@ModifyVariable(method = "setRotation", at = @At("HEAD"), argsOnly = true, ordinal = 1, require = 0)
	private float kv$pitch(float pitch) {
		return ExampleModClient.freeActive ? ExampleModClient.freePitch : pitch;
	}
}

@Mixin(Entity.class)
abstract class EntityKv {
	@Inject(method = "turn", at = @At("HEAD"), cancellable = true, require = 0)
	private void kv$turn(double yaw, double pitch, CallbackInfo ci) {
		if ((Object) this == Minecraft.getInstance().player && ExampleModClient.turnFree(yaw, pitch)) ci.cancel();
	}
}

@Mixin(ItemInHandRenderer.class)
abstract class HandKv {
	@Inject(method = "applyItemArmTransform", at = @At("TAIL"), require = 0)
	private void kv$hand(CallbackInfo ci, @Local(argsOnly = true) PoseStack pose, @Local(argsOnly = true) HumanoidArm arm) {
		ExampleModClient.hand(pose, arm);
	}

	@Inject(method = "applyItemArmAttackTransform", at = @At("HEAD"), cancellable = true, require = 0)
	private void kv$swing(CallbackInfo ci, @Local(argsOnly = true) PoseStack pose, @Local(argsOnly = true) HumanoidArm arm,
			@Local(argsOnly = true) float attack) {
		if (ExampleModClient.swing(pose, arm, attack)) ci.cancel();
	}
}

@Mixin(Hud.class)
abstract class HudKv {
	@Inject(method = "extractCrosshair", at = @At("HEAD"), cancellable = true, require = 0)
	private void kv$crosshair(CallbackInfo ci) {
		if (ExampleModClient.hideCrosshair()) ci.cancel();
	}

	@Inject(method = "extractEffects", at = @At("HEAD"), cancellable = true, require = 0)
	private void kv$effects(CallbackInfo ci) {
		if (ExampleModClient.hideEffects()) ci.cancel();
	}

	@Inject(method = {"extractVignette", "extractPortalOverlay", "extractConfusionOverlay", "extractTextureOverlay"},
			at = @At("HEAD"), cancellable = true, require = 0)
	private void kv$overlays(CallbackInfo ci) {
		if (ExampleModClient.hideOverlays()) ci.cancel();
	}
}

@Mixin(BossHealthOverlay.class)
abstract class BossKv {
	@Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true, require = 0)
	private void kv$boss(CallbackInfo ci) {
		if (ExampleModClient.hideBoss()) ci.cancel();
	}
}

@Mixin(GameRenderer.class)
abstract class GameRendererKv {
	@Inject(method = "bobHurt", at = @At("HEAD"), cancellable = true, require = 0)
	private void kv$hurt(CallbackInfo ci) {
		if (ExampleModClient.noHurtCam()) ci.cancel();
	}
}

@Mixin(PlayerTabOverlay.class)
abstract class TabKv {
	@ModifyConstant(method = "getPlayerInfos", constant = @Constant(longValue = 80L), require = 0)
	private long kv$limit(long original) {
		return ExampleModClient.tabLimit(original);
	}
}

@Mixin(ClientClockManager.class)
abstract class ClockKv {
	@ModifyReturnValue(method = "getTotalTicks", at = @At("RETURN"), require = 0)
	private long kv$time(long original) {
		return ExampleModClient.time(original);
	}
}
