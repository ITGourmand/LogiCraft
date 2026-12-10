package io.github.itgourmand.logicraft.fabric;

import io.github.itgourmand.logicraft.client.EditorClient;
import io.github.itgourmand.logicraft.network.EditorPayloads;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

public final class LogiCraftFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(EditorPayloads.OpenPart.TYPE, (payload, context) -> EditorClient.receiveOpenPart(payload));
        ClientPlayNetworking.registerGlobalReceiver(EditorPayloads.LiveState.TYPE, (payload, context) -> EditorClient.receiveLiveState(payload));
        ClientPlayNetworking.registerGlobalReceiver(EditorPayloads.Feedback.TYPE, (payload, context) -> EditorClient.receiveFeedback(payload));
    }
}
