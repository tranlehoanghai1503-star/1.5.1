package com.hai.selldonutsmp.util;

import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Doc gia trong mo ta (lore) cua mon do tren /ah, /order...
 * Dau $ co the la chu $, mot bieu tuong/ky tu dac biet, hoac khong co gi: mot dong chi gom "ky hieu + so tien"
 * (vi du "$ 39.6K") van duoc nhan.
 */
public final class PriceReader {
    // Mot dong chi gom ky hieu (khong phai chu/so) roi den so tien, co the co chu each o cuoi
    private static final Pattern SYMBOL_THEN_NUMBER =
        Pattern.compile("(?i)^[^\\p{L}\\p{N}]*([\\d,]+(?:\\.\\d+)?[kmbt]?)(?:\\s*(?:each|ea))?\\s*$");

    private PriceReader() {}

    /** Tra ve gia, hoac -1 neu khong doc duoc. afterDollar la regex ap vao phan chu sau dau $ (nhom 1 la so tien). */
    public static double read(ItemStack st, Pattern afterDollar) {
        LoreComponent lore = st.get(DataComponentTypes.LORE);
        if (lore == null) return -1;

        double fallback = -1;
        for (Text line : lore.lines()) {
            double v = lineValue(line, afterDollar);
            if (v < 0) continue;

            String low = line.getString().toLowerCase();
            if (low.contains("price") || low.contains("gia") || low.contains("each")) return v;
            if (fallback < 0) fallback = v;
        }
        return fallback;
    }

    private static double lineValue(Text line, Pattern afterDollar) {
        String plain = line.getString().trim();

        Matcher m = SYMBOL_THEN_NUMBER.matcher(plain);
        if (m.find()) {
            try {
                return Money.parse(m.group(1));
            } catch (Exception ignored) {
            }
        }

        String after = ChatPrice.after(line, false);            // dau $ bat ky
        if (after == null) after = ChatPrice.after(line, true); // hoac ky hieu xanh la dung thay dau $
        if (after != null) {
            Matcher m2 = afterDollar.matcher(after);
            if (m2.find()) {
                try {
                    return Money.parse(m2.group(1));
                } catch (Exception ignored) {
                }
            }
        }
        return -1;
    }
}
