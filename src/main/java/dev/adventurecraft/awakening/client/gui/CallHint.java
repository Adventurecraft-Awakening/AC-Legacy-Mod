package dev.adventurecraft.awakening.client.gui;

import dev.adventurecraft.awakening.js.CodeSite;
import dev.adventurecraft.awakening.js.ScopeInspector.Signature;
import dev.adventurecraft.awakening.js.TypeLabel;
import dev.adventurecraft.awakening.text.TextLayout;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** How to call the function around the cursor. Shows one overload at a time, like the parameter hints of VS Code. */
final class CallHint {

    private @Nullable CodeSite.Call call;
    private List<Signature> signatures = List.of();
    private TypeLabel owner = TypeLabel.NONE;

    private int selected;
    /** Whether the player selected the overload. It then stays while the arguments are typed. */
    private boolean isPicked;
    private boolean isDismissed;
    /** The selected overload, or null if there is nothing to show. */
    private @Nullable TextLayout text;

    /**
     * @param signatures the overloads, those with fewer parameters first; empty if they aren't known
     * @param owner the type that the function is a member of, or empty
     */
    void update(@Nullable CodeSite.Call call, List<Signature> signatures, TypeLabel owner) {
        if (call == null || signatures.isEmpty()) {
            this.clear();
            return;
        }
        boolean isSameCall = this.call != null && this.call.start() == call.start() &&
            this.call.name().equals(call.name()) && this.signatures.equals(signatures);
        this.isPicked &= isSameCall;
        this.isDismissed &= isSameCall && this.call.argument() == call.argument();

        this.call = call;
        this.signatures = signatures;
        this.owner = owner;
        if (!this.isPicked) {
            this.selected = findOverload(signatures, call.count());
        }
        this.layout();
    }

    /** Finds the first overload that takes as many arguments, or else the one that takes the most. */
    private static int findOverload(List<Signature> signatures, int count) {
        for (int i = 0; i < signatures.size(); i++) {
            if (signatures.get(i).parameters().size() >= count) {
                return i;
            }
        }
        return signatures.size() - 1;
    }

    private void layout() {
        this.text = this.isDismissed
            ? null
            : this.signatures.get(this.selected).highlight(this.owner, this.call.name(), this.call.argument());
    }

    /**
     * Selects the next overload, or the previous one with a negative amount. It goes on at the other end.
     *
     * @return false if there is no other to select
     */
    boolean moveSelection(int amount) {
        if (this.text == null || this.signatures.size() < 2) {
            return false;
        }
        this.selected = Math.floorMod(this.selected + amount, this.signatures.size());
        this.isPicked = true;
        this.layout();
        return true;
    }

    /**
     * Hides the hint until the cursor is in another argument or call.
     *
     * @return false if there was none
     */
    boolean dismiss() {
        if (this.text == null) {
            return false;
        }
        this.isDismissed = true;
        this.text = null;
        return true;
    }

    void clear() {
        this.call = null;
        this.signatures = List.of();
        this.isPicked = false;
        this.isDismissed = false;
        this.text = null;
    }

    @Nullable TextLayout getText() {
        return this.text;
    }

    /** Which overload is selected, such as "2/3". Empty if there is only one. */
    String getCounter() {
        int count = this.signatures.size();
        return count < 2 ? "" : (this.selected + 1) + "/" + count;
    }
}
