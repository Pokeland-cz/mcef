/*
 *     MCEF (Minecraft Chromium Embedded Framework)
 *     Copyright (C) 2023 CinemaMod Group
 *
 *     This library is free software; you can redistribute it and/or
 *     modify it under the terms of the GNU Lesser General Public
 *     License as published by the Free Software Foundation; either
 *     version 2.1 of the License, or (at your option) any later version.
 *
 *     This library is distributed in the hope that it will be useful,
 *     but WITHOUT ANY WARRANTY; without even the implied warranty of
 *     MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 *     Lesser General Public License for more details.
 *
 *     You should have received a copy of the GNU Lesser General Public
 *     License along with this library; if not, write to the Free Software
 *     Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston, MA  02110-1301
 *     USA
 */

package com.cinemamod.mcef.internal;

import java.util.function.IntUnaryOperator;

import static org.lwjgl.glfw.GLFW.*;

/**
 * Makes the numeric keypad type in text fields on Windows.
 * <p>
 * On Windows the native side derives the virtual key of a key event from its
 * scancode, and the scancodes of the keypad digits and the keypad decimal key
 * are those of End, Down, Page Down, Left, Right, Home, Up, Page Up, Insert
 * and Delete. The browser therefore sees a navigation key, and when it acts on
 * one (moving the caret, scrolling, deleting) it drops the character that
 * follows. With Num Lock on, 1, 2, 4, 6, 7 and 8 could not be typed into a
 * text field at all, and 3 and 9 not inside anything that scrolls.
 * <p>
 * GLFW does not report the state of Num Lock, but it does send a character
 * right after the key press when the key types one. A keypad press is
 * therefore held back until the next input event: if that is the character
 * the key types, the press goes out as the matching key of the main block
 * (which the browser does not act on), otherwise it goes out unchanged as the
 * navigation key it is.
 */
public final class MCEFKeypadInput {
    /**
     * Receives the key events to pass on to the browser.
     */
    public interface Sender {
        void sendKey(boolean press, int keyCode, long scanCode, int modifiers);
    }

    /**
     * Modifiers with which a keypad key does not type its character.
     */
    private static final int COMMAND_MODIFIERS = GLFW_MOD_CONTROL | GLFW_MOD_ALT | GLFW_MOD_SUPER;
    private static final int DECIMAL = 10;
    private static final int NONE = -1;

    private final Sender sender;
    private final IntUnaryOperator scanCodes;
    /**
     * The keypad press that is waiting for the next input event, or {@link #NONE}.
     */
    private int heldKey = NONE;
    private long heldScanCode;
    private int heldModifiers;
    /**
     * Keypad keys whose press went out as a key of the main block; their
     * release has to go out as the same key.
     */
    private final boolean[] typing = new boolean[DECIMAL + 1];

    /**
     * @param sender    where the key events go
     * @param scanCodes the scancode of a GLFW key (glfwGetKeyScancode)
     */
    public MCEFKeypadInput(Sender sender, IntUnaryOperator scanCodes) {
        this.sender = sender;
        this.scanCodes = scanCodes;
    }

    /**
     * @return true if the press was taken over and must not be sent by the caller
     */
    public boolean press(int keyCode, long scanCode, int modifiers) {
        flush();
        if (index(keyCode) == NONE || (modifiers & COMMAND_MODIFIERS) != 0) {
            return false;
        }
        heldKey = keyCode;
        heldScanCode = scanCode;
        heldModifiers = modifiers;
        return true;
    }

    /**
     * To be called before a typed character is sent.
     */
    public void typed(char c) {
        if (heldKey == NONE) {
            return;
        }
        int index = index(heldKey);
        if (!types(index, c)) {
            flush();
            return;
        }
        int key = mainBlockKey(index);
        int modifiers = heldModifiers;
        heldKey = NONE;
        typing[index] = true;
        sender.sendKey(true, key, scanCodes.applyAsInt(key), modifiers);
    }

    /**
     * @return true if the release was taken over and must not be sent by the caller
     */
    public boolean release(int keyCode, int modifiers) {
        flush();
        int index = index(keyCode);
        if (index == NONE || !typing[index]) {
            return false;
        }
        typing[index] = false;
        int key = mainBlockKey(index);
        sender.sendKey(false, key, scanCodes.applyAsInt(key), modifiers);
        return true;
    }

    /**
     * Forgets a press that is still waiting, e.g. when the browser loses focus.
     */
    public void reset() {
        heldKey = NONE;
    }

    /**
     * No character followed: the held press was plain navigation.
     */
    private void flush() {
        if (heldKey == NONE) {
            return;
        }
        int key = heldKey;
        heldKey = NONE;
        sender.sendKey(true, key, heldScanCode, heldModifiers);
    }

    private static int index(int keyCode) {
        if (keyCode >= GLFW_KEY_KP_0 && keyCode <= GLFW_KEY_KP_9) {
            return keyCode - GLFW_KEY_KP_0;
        }
        return keyCode == GLFW_KEY_KP_DECIMAL ? DECIMAL : NONE;
    }

    private static boolean types(int index, char c) {
        // the decimal key types a comma in many layouts
        return index == DECIMAL ? (c == '.' || c == ',') : c == '0' + index;
    }

    private static int mainBlockKey(int index) {
        return index == DECIMAL ? GLFW_KEY_PERIOD : GLFW_KEY_0 + index;
    }
}
