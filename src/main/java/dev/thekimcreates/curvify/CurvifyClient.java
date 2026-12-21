package dev.thekimcreates.curvify;

import dev.thekimcreates.curvify.client.CurvifyClientNetworking;
import dev.thekimcreates.curvify.client.CurvedPsdModel;
import net.fabricmc.api.ClientModInitializer;

public final class CurvifyClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        CurvifyClientNetworking.registerReceivers();
        CurvedPsdModel.register();
    }
}
