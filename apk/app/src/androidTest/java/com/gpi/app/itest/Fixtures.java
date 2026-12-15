package com.gpi.app.itest;

/**
 * Signed update packages for the device tests: made-up rows ("Test fixture, not a real case"), signed with
 * development key 1 through the generator's own buildPackage (QR/generator/lib/package.js). They work only with the
 * development public key; issue them again when production keys replace it (GPI-DOC-10 NC-01).
 * RES_*: resistance (CN seq 1 with AMARE and ECHCRU, CN seq 2 with one case, KR seq 1 with an unknown pest code, CN_OLD: a new id with the old sequence 1);
 * REG_*: registrations (CN seq 1 Alpha and Beta, CN seq 2 Gamma, KR seq 1 Delta); REV_1: GPI-DEV-1 revoked
 * 2026-12-01 and GPI-DEV-2 without a day; KNOW_1 and KNOW_2: the same document title with another text.
 */
final class Fixtures {
    private Fixtures() {}

    static final String RES_CN_1 = "GPIPKG1:AQF7InR5cGUiOiJyZXNpc3RhbmNlIiwiaWQiOiJERVYtUkVTLUNOLTEiLCJzZXEiOjEsImNyZWF0ZWQiOiIyMDI2LTEyLTE1IiwiY2"
            + "91bnRyeSI6IkNOIiwiaXRlbXMiOlt7InBlc3RfY29kZSI6IkFNQVJFIiwibW9hX3N5c3RlbSI6IkhSQUMiLCJtb2FfZ3JvdXAiOiIyIiwiY291"
            + "bnRyeSI6IkNOIiwiZmlyc3RfeWVhciI6MjAxMCwiYWN0aXZlX2luZ3JlZGllbnQiOiJ0ZXN0IGFpIiwibm90ZSI6InRlc3QgZml4dHVyZSIsIn"
            + "NvdXJjZSI6IlRlc3QgZml4dHVyZSwgbm90IGEgcmVhbCBjYXNlIn0seyJwZXN0X2NvZGUiOiJFQ0hDUlUiLCJtb2Ffc3lzdGVtIjoiSFJBQyIs"
            + "Im1vYV9ncm91cCI6IjEiLCJjb3VudHJ5IjoiQ04iLCJmaXJzdF95ZWFyIjoyMDEwLCJhY3RpdmVfaW5ncmVkaWVudCI6InRlc3QgYWkiLCJub3"
            + "RlIjoidGVzdCBmaXh0dXJlIiwic291cmNlIjoiVGVzdCBmaXh0dXJlLCBub3QgYSByZWFsIGNhc2UifV19FBxqQq+a6PF3UQzzwPBK32OJ4O1r"
            + "IZ6pt9uTwc+LI1QOub/Z+tmYx7sHltAGxrdDynIOwB4TK8AHcJ7zhZnvDNtYiyfF9BdPUZpqnS2wtb+nH/yXhjQ67PPFxjOtMCA5yecjixvF6b"
            + "PsP4J3YzH1gdZoinb7tVgeh1WNgWDEF5vfPeIzKIwSadMPsh/Kiyp7QoojI3rtUPtICG2I2jSXGcxnTl4S8pvmt1dGCGGX0Ao3ohH5jNA9IKip"
            + "zgxaYqiHYnTCejvVhyFlBKAKfoVbLB8VsheS8E0Fje2wbINuD72RsfZg7V8tllU+Jn/Ya8Ppl1zBE4TMKPe65+Yv/Zfbzw==";

    static final String RES_CN_2 = "GPIPKG1:AQF7InR5cGUiOiJyZXNpc3RhbmNlIiwiaWQiOiJERVYtUkVTLUNOLTIiLCJzZXEiOjIsImNyZWF0ZWQiOiIyMDI2LTEyLTE1IiwiY2"
            + "91bnRyeSI6IkNOIiwiaXRlbXMiOlt7InBlc3RfY29kZSI6IkFNQVJFIiwibW9hX3N5c3RlbSI6IkhSQUMiLCJtb2FfZ3JvdXAiOiI5IiwiY291"
            + "bnRyeSI6IkNOIiwiZmlyc3RfeWVhciI6MjAxMCwiYWN0aXZlX2luZ3JlZGllbnQiOiJ0ZXN0IGFpIiwibm90ZSI6InRlc3QgZml4dHVyZSIsIn"
            + "NvdXJjZSI6IlRlc3QgZml4dHVyZSwgbm90IGEgcmVhbCBjYXNlIn1dfRF5RCbdL7WdJ1CQQLJyduNRgoIal+f+WzHumjo4N8vDnoJx58As+uec"
            + "af+cDh+9Cks8B+Crv7c1JVOQSIt5tfoe3dxPisnYijXgpL2OaKRLrK6OHaLuRxsaO3p3vbbZUS1C1DpOk6IYkvs784s4Ao43MKBZRV+Z/CIysB"
            + "mlgicfr8Wa8IQ7iZmV4GB9cUFV4na5QCGXgNwQbzxOOCEMYR9+aoRPgwpoBWYb75vUBqV8Eq33v8hn8ZF0UvSWE6VA2NdG5FWaKnQUFQk5o3Ne"
            + "+ZBWRR1dvdd16sohy9ekVHMfFdRQLh6Md8AL8Qn3gRp0FPjD7KIvac828EbLCmYS7Qw=";

    static final String RES_KR_1 = "GPIPKG1:AQF7InR5cGUiOiJyZXNpc3RhbmNlIiwiaWQiOiJERVYtUkVTLUtSLTEiLCJzZXEiOjEsImNyZWF0ZWQiOiIyMDI2LTEyLTE1IiwiY2"
            + "91bnRyeSI6IktSIiwiaXRlbXMiOlt7InBlc3RfY29kZSI6Ik5PU1VDSCIsIm1vYV9zeXN0ZW0iOiJIUkFDIiwibW9hX2dyb3VwIjoiMiIsImNv"
            + "dW50cnkiOiJLUiIsImZpcnN0X3llYXIiOjIwMTAsImFjdGl2ZV9pbmdyZWRpZW50IjoidGVzdCBhaSIsIm5vdGUiOiJ0ZXN0IGZpeHR1cmUiLC"
            + "Jzb3VyY2UiOiJUZXN0IGZpeHR1cmUsIG5vdCBhIHJlYWwgY2FzZSJ9XX2ZPuUoZ6yZ+V7PVQnO3aGrmdu0qjfdf41InIe3qu6tWl7AtaO3aA8L"
            + "v4x1nAhdN0g8GnuHHsm103Tnyq35UXJTGRaeaWjVx+VCrlFmGxHS0ieOpi8I1MbbG4q+HNV2Fn5qoqPYBSBVFf10JEIrWgNX2JUDkiymhcZbRa"
            + "KZ/plSgbcLYXJYIfp5iajJTG3VGg0pCOnDTZwkhEMtnlDk+DYS6li7Lfpcrho4FhfI8HfFGKBpm//6q8FxDHc3b5yseQrvsx8+5QiJ1/fWQTtb"
            + "bqZ1z4+BRk9yhmJQrc45XCuRnM0YQ3KtUL6nQC7XMY/xnhPlEMHXMTbp8HXfNydondXC";

    static final String REG_CN_1 = "GPIPKG1:AQF7InR5cGUiOiJyZWdpc3RyYXRpb25zIiwiaWQiOiJERVYtUkVHLUNOLTEiLCJzZXEiOjEsImNyZWF0ZWQiOiIyMDI2LTEyLTE1Ii"
            + "wiY291bnRyeSI6IkNOIiwiaXRlbXMiOlt7InByb2R1Y3RfbmFtZSI6IkFscGhhIiwiYWN0aXZlX2luZ3JlZGllbnQiOiJ0ZXN0IGFpIiwibW9h"
            + "X2dyb3VwIjoiNEEiLCJyZWdpc3RyYXRpb25fbm8iOiJQRC1BbHBoYSIsInRhcmdldF9wZXN0cyI6ImFwaGlkcyIsImNyb3BzIjoicmljZSIsIn"
            + "BoaV9kYXlzIjo3LCJyZWlfaG91cnMiOjEyLCJ2YWxpZF91bnRpbCI6IjIwMjctMTItMzEiLCJwb2xsaW5hdG9yX3Jpc2siOiJoaWdoIiwicG9s"
            + "bGluYXRvcl9zb3VyY2UiOiJGaXh0dXJlIGxhYmVsIn0seyJwcm9kdWN0X25hbWUiOiJCZXRhIiwiYWN0aXZlX2luZ3JlZGllbnQiOiJ0ZXN0IG"
            + "FpIiwibW9hX2dyb3VwIjoiNEEiLCJyZWdpc3RyYXRpb25fbm8iOiJQRC1CZXRhIiwidGFyZ2V0X3Blc3RzIjoiYXBoaWRzIiwiY3JvcHMiOiJy"
            + "aWNlIiwicGhpX2RheXMiOjcsInJlaV9ob3VycyI6MTIsInZhbGlkX3VudGlsIjoiMjAyNy0xMi0zMSJ9XX3GJbaxayAYWz0ITgMmNMpMTqGzwo"
            + "//k9iPtasmAqzI+FVlxFbFpfl5wNgkoq9gSLoTRqfjMLWkS3iju9UuW+Yuhe5mqSpN269bcM8zv5kGtypKy+Gxub3YN14MKP0JO13yXolLgRUj"
            + "nzAIkPQRjwGQinxjGotTaGLZTPdziD3hU9gXP6cAiFoP/VPdBrXGnvU6Vkq7fuTJs/KspJMzoMl7Fa4lC47aiyQvmbRM+PZpBukwfZzYIJQHAU"
            + "3mrSQw375v7L7j2vrPKX5NpSNBYGnn3JCyx8/2+WzuAFuvlklJJwyYHOPwzEt91Krfg8fa9tk1QMrlz9gx1cM2eHXRbnT8";

    static final String REG_CN_2 = "GPIPKG1:AQF7InR5cGUiOiJyZWdpc3RyYXRpb25zIiwiaWQiOiJERVYtUkVHLUNOLTIiLCJzZXEiOjIsImNyZWF0ZWQiOiIyMDI2LTEyLTE1Ii"
            + "wiY291bnRyeSI6IkNOIiwiaXRlbXMiOlt7InByb2R1Y3RfbmFtZSI6IkdhbW1hIiwiYWN0aXZlX2luZ3JlZGllbnQiOiJ0ZXN0IGFpIiwibW9h"
            + "X2dyb3VwIjoiNEEiLCJyZWdpc3RyYXRpb25fbm8iOiJQRC1HYW1tYSIsInRhcmdldF9wZXN0cyI6ImFwaGlkcyIsImNyb3BzIjoicmljZSIsIn"
            + "BoaV9kYXlzIjo3LCJyZWlfaG91cnMiOjEyLCJ2YWxpZF91bnRpbCI6IjIwMjctMTItMzEiLCJwb2xsaW5hdG9yX3Jpc2siOiJoaWdoIiwicG9s"
            + "bGluYXRvcl9zb3VyY2UiOiJGaXh0dXJlIGxhYmVsIn1dfR67TsV7dEaQjFqAz27JT3JB274N2XCTRMC381jTixTJCI0Ewgg3ipUCjO1ML26Plo"
            + "yPpD2rHTsbpoKOQwTwlHnGj1yi1gs2btSEJymo9mYwW8eO8Ej+wYvyrI6yL1K5fMHeq7x9L0OEjorkQBe617vGlZwzZSUKXZ/tnYUboYfZjNs8"
            + "2XgBoEwuOfmdT68Ur5bVq/JMzBS+N0xnXlVKNzTVMbxEWv+vsMnCGC8rt8uIDiqdWt7p7kocyYZzzX6KZWY087Eop9YI55/7W+vj8R7FCA8cml"
            + "8dKULM6DG92/SDOL3AHwlmtvLxet+HFGTsDpwm8X0QkMMqrpA1CT6v7Xk=";

    static final String REG_KR_1 = "GPIPKG1:AQF7InR5cGUiOiJyZWdpc3RyYXRpb25zIiwiaWQiOiJERVYtUkVHLUtSLTEiLCJzZXEiOjEsImNyZWF0ZWQiOiIyMDI2LTEyLTE1Ii"
            + "wiY291bnRyeSI6IktSIiwiaXRlbXMiOlt7InByb2R1Y3RfbmFtZSI6IkRlbHRhIiwiYWN0aXZlX2luZ3JlZGllbnQiOiJ0ZXN0IGFpIiwibW9h"
            + "X2dyb3VwIjoiNEEiLCJyZWdpc3RyYXRpb25fbm8iOiJQRC1EZWx0YSIsInRhcmdldF9wZXN0cyI6ImFwaGlkcyIsImNyb3BzIjoicmljZSIsIn"
            + "BoaV9kYXlzIjo3LCJyZWlfaG91cnMiOjEyLCJ2YWxpZF91bnRpbCI6IjIwMjctMTItMzEiLCJwb2xsaW5hdG9yX3Jpc2siOiJoaWdoIiwicG9s"
            + "bGluYXRvcl9zb3VyY2UiOiJGaXh0dXJlIGxhYmVsIn1dfVjLc/5ylmUTzcwtk/niWdCduV1oE/02TbVjrKsbb55p86zdHQX2CR4DY//ZY9qSN8"
            + "tYhO4avVn9kFuQtEN3aKHB7dCD8L+GKmosaSyRd00gj3Kw0GCyufegOBz8xGL9az9HKXG7zKHYQKve+oDZHCBjmYGsaI9TBUsJqwOPh96hc0mz"
            + "VBJw/jbposcY2nFmjY3ZiEAFBLOURKYixcvdJ5hZTSKsB3ChnWctoBk9utm3F7PjGMrm8BqONwXvA6Ubq3eyo6WsUNJN9D2nrpop5bY5xF3lnk"
            + "IsdFzZs6grmkYx6bO9cyWAkLvBgF/Z/XBywhKoC6AlVmCiBuaa7u1KHNY=";

    static final String REV_1 = "GPIPKG1:AQF7InR5cGUiOiJyZXZvY2F0aW9ucyIsImlkIjoiREVWLVJFVi0xIiwic2VxIjoxLCJjcmVhdGVkIjoiMjAyNi0xMi0xNSIsIml0ZW"
            + "1zIjpbeyJsaWNlbnNlX2lkIjoiR1BJLURFVi0xIiwiZGF5IjoiMjAyNi0xMi0wMSJ9LHsibGljZW5zZV9pZCI6IkdQSS1ERVYtMiJ9XX1Zf6AQ"
            + "bu6Q1mfXRgBNUsLNx6Gc10/KeFtf4BdOaCf1ZSYCGihxZNKrYne/A3ZxytJwZ8D9gf8cBkuKux4AT71gCcF+2Z7xpV4puqIDPys8rk5iqW1fEr"
            + "V2wWehUqT/+xlC3mmrLwmAGIWETaBsqqUvTRDj2l1JFNSBtmld+4tfWxv37iX2SgbzPuet6DxKzscuRAA0nuMc+QXPvANcfM2kfYsYTshszkiz"
            + "wIEZ8U1SMSwJEcoZ7EV/8EuPCwPwEYX8XCHqGOzrhsJKvpVFka7ewye8rUpUFqIxVyC5AEm4hT9soFosewAS1qFMiSkuX9DRNTGP8lZ2U0y+D1"
            + "UwN0SM";

    static final String RES_CN_OLD = "GPIPKG1:AQF7InR5cGUiOiJyZXNpc3RhbmNlIiwiaWQiOiJERVYtUkVTLUNOLU9MRCIsInNlcSI6MSwiY3JlYXRlZCI6IjIwMjYtMTItMTUiLC"
            + "Jjb3VudHJ5IjoiQ04iLCJpdGVtcyI6W3sicGVzdF9jb2RlIjoiQU1BUkUiLCJtb2Ffc3lzdGVtIjoiSFJBQyIsIm1vYV9ncm91cCI6IjIiLCJj"
            + "b3VudHJ5IjoiQ04iLCJmaXJzdF95ZWFyIjoyMDEwLCJhY3RpdmVfaW5ncmVkaWVudCI6InRlc3QgYWkiLCJub3RlIjoidGVzdCBmaXh0dXJlIi"
            + "wic291cmNlIjoiVGVzdCBmaXh0dXJlLCBub3QgYSByZWFsIGNhc2UifV19QrlIU8HAWegULIXNwJ35cU8i5YlWZRPRvbv54hC02wS4/TrPKgXb"
            + "lIg0pII4E/soJr4dv3aJwomdu7Mv/LewDpUOK0SGeShcroiMZwE6quUzE5l6Qy+cdIrOxhmhoX7w3FK5NuDCaH5AfHDTzUlqaNcuThpWzqwFh/"
            + "j6PO0521ZCFkgS7zX8zD3Td4cXMzB5TKxdAyMb4ZntTM88fbTqkziFrWrWdTkcVovKbeRUTAqYf85CRWML7WSr/Xvkop2CylGVnaaXWqwOJFVX"
            + "SgyOPhbd5E+mf6C0+J+AsN3RiWQcKyaisj8d1C6c6smYM5viu3rlmZxiEUjzS/HnP67//Q==";

    static final String KNOW_1 = "GPIPKG1:AQF7InR5cGUiOiJrbm93bGVkZ2UiLCJpZCI6IkRFVi1LTk9XLTEiLCJzZXEiOjEsImNyZWF0ZWQiOiIyMDI2LTEyLTE1IiwiaXRlbX"
            + "MiOlt7InRpdGxlIjoiRGV2aWNlIHRlc3QgZG9jdW1lbnQiLCJjYXRlZ29yeSI6IlRlc3QiLCJib2R5IjoiWnl4d3Z1dCBmaXJzdCB0ZXh0Iiwi"
            + "c291cmNlIjoiVGVzdCBmaXh0dXJlLCBub3QgYSByZWFsIGNhc2UifV19ezvY30/uzF9TC51AMavuqzipwi5hh6i52vKYrFcVUBTRjGj62/cxeE"
            + "/u4+MY52a7yktkCx+0XBBTzGp0rya1kyEfVG60erOLwUIvScOQUSGbOIjgtJaD9yhEuP9Tv2xiK7zt2dcGQEYdc9z/VziJHLyfQN3AamgQcq5b"
            + "b5U2m0y8OUgEAFD1VdRpl0PJLJyvoGC1osPX9bX1T9SjUjrmmkxHdZ0GCKshI8HbERM/9IhjF1qopSh7B0bvOmhwD3OAi1yS7no2LzIxNIC2yr"
            + "UcPDcO0pmkt17XNBj/y3bT3jS53IL/bUgo82mfugFqac+Tf5Xd8CTojcCzz/luOom1bw==";

    static final String KNOW_2 = "GPIPKG1:AQF7InR5cGUiOiJrbm93bGVkZ2UiLCJpZCI6IkRFVi1LTk9XLTIiLCJzZXEiOjIsImNyZWF0ZWQiOiIyMDI2LTEyLTE1IiwiaXRlbX"
            + "MiOlt7InRpdGxlIjoiRGV2aWNlIHRlc3QgZG9jdW1lbnQiLCJjYXRlZ29yeSI6IlRlc3QiLCJib2R5IjoiUXBvbm1sIHNlY29uZCB0ZXh0Iiwi"
            + "c291cmNlIjoiVGVzdCBmaXh0dXJlLCBub3QgYSByZWFsIGNhc2UifV19pmICI0oDhEmh0dygS6n7l9Cxxo/ud0zzW09JwAhOufRRwbokC3X083"
            + "MwoYnJwcnw88whKANZnIi9jn06GWtEV+A1x99FGcnuLMJH3iMjlOQU2zGj9o1q+v588IBGxJpNXhmXUrTzfOAGRXKwhvuF58QmPhMJlBxKFInE"
            + "G5LoPz73TNbf2pbFuP+EIAZ+eD5tnjKNpM92N6GVD3hCpgGx5xdmroZvkf2pInRt+zKl4fLAi4IWk3qWGb133ls3MzroABrFCHVX2JsUr/FAYZ"
            + "HXKkVLBtlRaIRkLBnLeDWcw83WH+6/yvZM2eTIP4Yd0xpYoNL0WhZNgbBMah7OLeQBRg==";
}
