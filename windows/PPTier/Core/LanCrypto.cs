using System;
using System.Buffers.Binary;
using System.Security.Cryptography;
using System.Text;

namespace PPTier.Core;

/** The maths of the Wi-Fi link: fresh keys per connection, a 4-digit code, and proofs. See docs/specs/wifi-link.md. */
internal static class LanCrypto
{
    public const int TagSize = 16;

    /** Everything both sides can work out once they have each other's public keys. */
    public sealed record Session(byte[] Transcript, byte[] PhoneToLaptop, byte[] LaptopToPhone, string Code);

    public static byte[] Hash(byte[] data) => SHA256.HashData(data);

    /** `body1..3` are the handshake messages exactly as they were sent. */
    public static Session Derive(ECDiffieHellman mine, byte[] phonePublicKey, byte[] body1, byte[] body2, byte[] body3)
    {
        using var theirs = ECDiffieHellman.Create();
        theirs.ImportSubjectPublicKeyInfo(phonePublicKey, out int read);
        if (read != phonePublicKey.Length || theirs.KeySize != 256) throw new CryptographicException("unexpected key");
        byte[] secret = mine.DeriveRawSecretAgreement(theirs.PublicKey);

        using var hash = IncrementalHash.CreateHash(HashAlgorithmName.SHA256);
        hash.AppendData(Encoding.UTF8.GetBytes("puppetier-lan-1"));
        hash.AppendData(Hash(body1));
        hash.AppendData(Hash(body2));
        hash.AppendData(Hash(body3));
        byte[] t = hash.GetHashAndReset();

        byte[] K(string info, int length) => HKDF.DeriveKey(HashAlgorithmName.SHA256, secret, length, t, Encoding.UTF8.GetBytes(info));
        uint code = BinaryPrimitives.ReadUInt32BigEndian(K("code", 4)) % 10000;
        var session = new Session(t, K("phone>laptop", 32), K("laptop>phone", 32), code.ToString("D4"));
        CryptographicOperations.ZeroMemory(secret);
        return session;
    }

    private static byte[] Nonce(ulong counter)
    {
        var nonce = new byte[12];
        BinaryPrimitives.WriteUInt64BigEndian(nonce.AsSpan(4), counter);
        return nonce;
    }

    public static byte[] Seal(AesGcm aes, ulong counter, byte[] plain)
    {
        var body = new byte[plain.Length + TagSize];
        aes.Encrypt(Nonce(counter), plain, body.AsSpan(0, plain.Length), body.AsSpan(plain.Length));
        return body;
    }

    /** Throws when the message was changed on the way. */
    public static byte[] Open(AesGcm aes, ulong counter, byte[] body)
    {
        if (body.Length < TagSize) throw new CryptographicException("message too short");
        var plain = new byte[body.Length - TagSize];
        aes.Decrypt(Nonce(counter), body.AsSpan(0, plain.Length), body.AsSpan(plain.Length), plain);
        return plain;
    }

    // ---------------------------------------------------------------- who is it?

    public static string Proof(byte[] linkKey, string who, byte[] transcript) => Convert.ToBase64String(Mac(linkKey, who, transcript));

    public static bool ProofMatches(byte[]? linkKey, string who, byte[] transcript, string? proof) =>
        linkKey != null && Decode(proof) is { } given && CryptographicOperations.FixedTimeEquals(given, Mac(linkKey, who, transcript));

    private static byte[] Mac(byte[] linkKey, string who, byte[] transcript)
    {
        var name = Encoding.UTF8.GetBytes(who);
        var data = new byte[name.Length + transcript.Length];
        name.CopyTo(data, 0);
        transcript.CopyTo(data, name.Length);
        return HMACSHA256.HashData(linkKey, data);
    }

    /** Base64 → bytes, or null when it's missing or isn't base64. */
    public static byte[]? Decode(string? base64)
    {
        if (string.IsNullOrEmpty(base64)) return null;
        try { return Convert.FromBase64String(base64); }
        catch (FormatException) { return null; }
    }
}
