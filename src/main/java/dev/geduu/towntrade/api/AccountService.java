package dev.geduu.towntrade.api;

import java.util.List;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** Server-thread API for charges and inventory transfers made by trusted installed services. */
public interface AccountService {
    enum Result {
        APPLIED, NOT_FOUND, BUSY, UNAVAILABLE, INSUFFICIENT, INVENTORY_CHANGED, CONFLICT
    }

    record SlotChange(int slot, ItemStack before, ItemStack after) {}

    OptionalLong balance(UUID player);

    /**
     * Uses an operation ID generated and durably saved by the caller. Zero copper is allowed for
     * inventory-only delivery. Successful receipts are retained for recovery across restarts.
     * Callbacks run on the server thread. A shutdown may interrupt the response.
     */
    CompletableFuture<Result> exchange(ServerPlayer player, UUID operation, long copper, List<SlotChange> changes);

    CompletableFuture<Result> result(UUID player, UUID operation);

    // Trusted server callers only. Positive net debits, negative net credits returned escrow.
    long buildQuote(java.util.Map<String,Integer> items);
    CompletableFuture<Result> buildExchange(ServerPlayer player, UUID operation, long net, List<SlotChange> changes, java.util.Map<String,Integer> items, long retail, boolean refund);
}
