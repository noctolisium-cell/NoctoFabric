package com.noctolisium.noctofabric.core.mixin;

import com.noctolisium.noctofabric.core.loader.NoctoModResourcePackProvider;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.RepositorySource;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Автоматически подключает NoctoModResourcePackProvider к PackRepository (клиент и сервер),
 * чтобы чистые NoctoFabricMod.json-моды подгружали свои папки assets/ и data/ без fabric.mod.json.
 */
@Mixin(PackRepository.class)
public abstract class NoctoPackRepositoryMixin {
    @Mutable
    @Shadow
    @Final
    private Set<RepositorySource> sources;

    @Inject(method = "<init>", at = @At("RETURN"), require = 0)
    private void noctofabric$addModResourceProvider(RepositorySource[] initialSources, CallbackInfo ci) {
        if (this.sources == null) {
            return;
        }
        Set<RepositorySource> extended = new LinkedHashSet<>(this.sources);
        extended.add(new NoctoModResourcePackProvider(PackType.CLIENT_RESOURCES));
        extended.add(new NoctoModResourcePackProvider(PackType.SERVER_DATA));
        this.sources = extended;
    }
}
