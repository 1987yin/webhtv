package com.fongmi.android.tv.player.cenc;

import java.security.GeneralSecurityException;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * CENC AES-CTR 解密。CTR 的密钥流是按位置可寻址的，所以任意切片都能单独解密：
 * 计数器初值 = 每样本 IV（8 字节）+ 块序号（8 字节大端），块序号 = 样本内偏移 / 16。
 */
final class CencCipher {

    private CencCipher() {
    }

    /**
     * 原地解密 {@code buffer[offset, offset+length)}，{@code keystreamOffset} 是这段明文在样本内的偏移。
     */
    static void decrypt(byte[] key, byte[] iv, int ivSize, long keystreamOffset, byte[] buffer, int offset, int length) throws GeneralSecurityException {
        if (length <= 0) return;
        byte[] counter = new byte[16];
        if (ivSize > 0) System.arraycopy(iv, 0, counter, 0, Math.min(ivSize, 16));
        long block = keystreamOffset / 16;
        for (int i = 0; i < 8; i++) counter[15 - i] = (byte) ((block >>> (i * 8)) & 0xff);
        Cipher cipher = Cipher.getInstance("AES/CTR/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(counter));
        int skip = (int) (keystreamOffset % 16);
        if (skip > 0) cipher.update(new byte[skip]);
        byte[] out = cipher.update(buffer, offset, length);
        System.arraycopy(out, 0, buffer, offset, length);
    }
}
