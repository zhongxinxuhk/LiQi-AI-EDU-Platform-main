declare module "sm-crypto" {
  export const sm2: {
    generateKeyPairHex(seed?: string | number): {
      privateKey: string;
      publicKey: string;
    };
    doEncrypt(message: string | number[], publicKey: string, cipherMode?: 0 | 1): string;
    doDecrypt(cipherText: string, privateKey: string, cipherMode?: 0 | 1, options?: { output?: "string" | "array" }): string | number[];
    verifyPublicKey(publicKey: string): boolean;
  };

  export const sm3: (message: string | number[]) => string;

  export const sm4: {
    encrypt(message: string | number[], key: string | number[], options?: { mode?: "cbc"; iv?: string | number[]; output?: "string" | "array"; padding?: "pkcs#5" | "pkcs#7" | "none" }): string | number[];
    decrypt(cipherText: string | number[], key: string | number[], options?: { mode?: "cbc"; iv?: string | number[]; output?: "string" | "array"; padding?: "pkcs#5" | "pkcs#7" | "none" }): string | number[];
  };
}
