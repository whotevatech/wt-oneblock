package net.wtworkshop.oneblock;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.advancements.critereon.ContextAwarePredicate;
import net.minecraft.advancements.critereon.EntityPredicate;
import net.minecraft.advancements.critereon.SimpleCriterionTrigger;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.Optional;

/**
 * Advancement trigger {@code wt_oneblock:phase_entered}, fired for players near a OneBlock when it enters a phase.
 * <pre>{"trigger": "wt_oneblock:phase_entered", "conditions": {"phase": "ns:caves"}}</pre>
 */
public class PhaseTrigger extends SimpleCriterionTrigger<PhaseTrigger.Instance> {
    @Override public Codec<Instance> codec() { return Instance.CODEC; }

    public void trigger(ServerPlayer player, ResourceLocation phase) {
        trigger(player, i -> i.phase().map(phase::equals).orElse(true));
    }

    public record Instance(Optional<ContextAwarePredicate> player, Optional<ResourceLocation> phase) implements SimpleCriterionTrigger.SimpleInstance {
        public static final Codec<Instance> CODEC = RecordCodecBuilder.create(i -> i.group(
                EntityPredicate.ADVANCEMENT_CODEC.optionalFieldOf("player").forGetter(Instance::player),
                ResourceLocation.CODEC.optionalFieldOf("phase").forGetter(Instance::phase)
        ).apply(i, Instance::new));
    }
}
