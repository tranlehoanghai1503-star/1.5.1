package com.hai.selldonutsmp.util;

/** Loc dong chat theo tu khoa (dung de bo qua cac dong co dau $ khong phai tien ban do). */
public final class ChatFilter {
    /** Cac dong bo qua mac dinh: tra tien, mua ban tren /ah... */
    public static final String DEFAULT_IGNORE = "you paid, paid you, auction, /ah, bought, purchase, listed, listing, expired, bid";

    private ChatFilter() {}

    /** true neu dong chat (da chuyen thanh chu thuong) chua it nhat mot tu khoa trong danh sach cach nhau boi dau phay. */
    public static boolean containsAny(String lowerMsg, String csv) {
        for (String k : csv.split(",")) {
            String key = k.trim().toLowerCase();
            if (!key.isEmpty() && lowerMsg.contains(key)) return true;
        }
        return false;
    }
}
