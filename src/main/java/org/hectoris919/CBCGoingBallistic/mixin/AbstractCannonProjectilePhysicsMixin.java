package org.hectoris919.CBCGoingBallistic.mixin;

import org.hectoris919.CBCGoingBallistic.Config;
import org.hectoris919.CBCGoingBallistic.ballistics.BallisticProjectileHelper;
import org.hectoris919.CBCGoingBallistic.ballistics.ProjectilePhysicsMath;
import org.hectoris919.CBCGoingBallistic.data.BallisticsParameterRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.config.DimensionMunitionPropertiesHandler;
import rbasamoyai.createbigcannons.munitions.config.FluidDragHandler;
import net.minecraft.world.level.material.FluidState;

@Mixin(AbstractCannonProjectile.class)
public abstract class AbstractCannonProjectilePhysicsMixin {

	@Unique
	private double goingballistic$syncedBaseDragCoefficient = Double.NaN;

	@Inject(method = "baseWriteSpawnData", at = @At("TAIL"))
	private void goingballistic$writeDragCoefficient(RegistryFriendlyByteBuf buffer, CallbackInfo ci) {
		AbstractCannonProjectile projectile = (AbstractCannonProjectile) (Object) this;
		buffer.writeDouble(ProjectilePhysicsMath.quadraticDragCoefficient(
				BallisticProjectileHelper.getProjectileMassKg(projectile),
				ProjectilePhysicsMath.referenceRadiusMeters(projectile),
				BallisticsParameterRegistry.projectileDragCoefficient(),
				BallisticsParameterRegistry.airDensity()
		));
	}

	@Inject(method = "baseReadSpawnData", at = @At("TAIL"))
	private void goingballistic$readDragCoefficient(RegistryFriendlyByteBuf buffer, CallbackInfo ci) {
		double coefficient = buffer.readDouble();
		this.goingballistic$syncedBaseDragCoefficient =
				Double.isFinite(coefficient) && coefficient >= 0.0D ? coefficient : Double.NaN;
	}

	@Inject(method = "getDefaultGravity", at = @At("HEAD"), cancellable = true)
	private void goingballistic$useEarthGravity(CallbackInfoReturnable<Double> cir) {
		if (Config.disableRealisticBallistics() || Config.disableRealisticProjectileGravity()) {
			return;
		}

		AbstractCannonProjectile projectile = (AbstractCannonProjectile) (Object) this;
		if (projectile.isNoGravity()) {
			cir.setReturnValue(0.0D);
			return;
		}

		double dimensionGravityMultiplier = DimensionMunitionPropertiesHandler
				.getProperties(projectile.level())
				.gravityMultiplier();

		cir.setReturnValue(ProjectilePhysicsMath.earthGravityBlocksPerTickSquared() * dimensionGravityMultiplier);
	}

	@Inject(method = "getDragForce", at = @At("HEAD"), cancellable = true)
	private void goingballistic$useCalculatedQuadraticDrag(CallbackInfoReturnable<Double> cir) {
		if (Config.disableRealisticBallistics() || Config.disableRealisticProjectileDrag()) {
			return;
		}

		AbstractCannonProjectile projectile = (AbstractCannonProjectile) (Object) this;

		double velocityBlocksPerTick = projectile.getDeltaMovement().length();
		if (!Double.isFinite(velocityBlocksPerTick) || velocityBlocksPerTick <= 0.0D) {
			cir.setReturnValue(0.0D);
			return;
		}

		double dimensionDragMultiplier = DimensionMunitionPropertiesHandler
				.getProperties(projectile.level())
				.dragMultiplier();

		FluidState fluid = projectile.level().getFluidState(projectile.blockPosition());
		double fluidDrag = fluid.isEmpty() ? 0.0D : FluidDragHandler.getFluidDrag(fluid);
		double densityMultiplier = Math.max(0.0D, dimensionDragMultiplier + fluidDrag);
		double dragAcceleration;
		if (projectile.level().isClientSide && Double.isFinite(this.goingballistic$syncedBaseDragCoefficient)) {
			dragAcceleration = this.goingballistic$syncedBaseDragCoefficient
					* densityMultiplier * velocityBlocksPerTick * velocityBlocksPerTick;
		} else {
			dragAcceleration = ProjectilePhysicsMath.dragAccelerationBlocksPerTickSquared(
					projectile,
					velocityBlocksPerTick,
					BallisticProjectileHelper.getProjectileMassKg(projectile),
					BallisticsParameterRegistry.projectileDragCoefficient(),
					BallisticsParameterRegistry.airDensity() * densityMultiplier
			);
		}

		cir.setReturnValue(Math.min(dragAcceleration, velocityBlocksPerTick));
	}
}