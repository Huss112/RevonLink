package me.revon.afk;

import java.util.HashMap;
import java.util.Map;

/** Converts text to small caps: ᴀ ʙ ᴄ ᴅ ᴇ ꜰ ɢ ʜ ɪ ᴊ ᴋ ʟ ᴍ ɴ ᴏ ᴘ ǫ ʀ ꜱ ᴛ ᴜ ᴠ ᴡ x ʏ ᴢ */
public final class SmallCaps {

    private static final Map<Character, Character> MAP = new HashMap<>();

    static {
        String from = "abcdefghijklmnopqrstuvwxyz";
        String to = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡxʏᴢ";
        for (int i = 0; i < from.length(); i++) {
            MAP.put(from.charAt(i), to.charAt(i));
        }
    }

    private SmallCaps() {}

    public static String convert(String input) {
        StringBuilder sb = new StringBuilder(input.length());
        for (char c : input.toCharArray()) {
            Character r = MAP.get(Character.toLowerCase(c));
            sb.append(r != null ? r : c);
        }
        return sb.toString();
    }
}
