import AppKit
import SwiftUI

/// Standard Tailwind CSS default color palette (sRGB hex shades 50–950).
/// Every surface, tint and semantic color in Settings picks from this palette rather than ad-hoc hex literals.
enum Tailwind {
    static let white: UInt32 = 0xFFFFFF
    static let black: UInt32 = 0x000000

    enum Slate {
        static let s50: UInt32 = 0xF8FAFC
        static let s100: UInt32 = 0xF1F5F9
        static let s200: UInt32 = 0xE2E8F0
        static let s300: UInt32 = 0xCBD5E1
        static let s400: UInt32 = 0x94A3B8
        static let s500: UInt32 = 0x64748B
        static let s600: UInt32 = 0x475569
        static let s700: UInt32 = 0x334155
        static let s800: UInt32 = 0x1E293B
        static let s900: UInt32 = 0x0F172A
        static let s950: UInt32 = 0x020617
    }

    enum Gray {
        static let s50: UInt32 = 0xF9FAFB
        static let s100: UInt32 = 0xF3F4F6
        static let s200: UInt32 = 0xE5E7EB
        static let s300: UInt32 = 0xD1D5DB
        static let s400: UInt32 = 0x9CA3AF
        static let s500: UInt32 = 0x6B7280
        static let s600: UInt32 = 0x4B5563
        static let s700: UInt32 = 0x374151
        static let s800: UInt32 = 0x1F2937
        static let s900: UInt32 = 0x111827
        static let s950: UInt32 = 0x030712
    }

    enum Zinc {
        static let s50: UInt32 = 0xFAFAFA
        static let s100: UInt32 = 0xF4F4F5
        static let s200: UInt32 = 0xE4E4E7
        static let s300: UInt32 = 0xD4D4D8
        static let s400: UInt32 = 0xA1A1AA
        static let s500: UInt32 = 0x71717A
        static let s600: UInt32 = 0x52525B
        static let s700: UInt32 = 0x3F3F46
        static let s800: UInt32 = 0x27272A
        static let s900: UInt32 = 0x18181B
        static let s950: UInt32 = 0x09090B
    }

    enum Neutral {
        static let s50: UInt32 = 0xFAFAFA
        static let s100: UInt32 = 0xF5F5F5
        static let s200: UInt32 = 0xE5E5E5
        static let s300: UInt32 = 0xD4D4D4
        static let s400: UInt32 = 0xA3A3A3
        static let s500: UInt32 = 0x737373
        static let s600: UInt32 = 0x525252
        static let s700: UInt32 = 0x404040
        static let s800: UInt32 = 0x262626
        static let s900: UInt32 = 0x171717
        static let s950: UInt32 = 0x0A0A0A
    }

    enum Stone {
        static let s50: UInt32 = 0xFAFAF9
        static let s100: UInt32 = 0xF5F5F4
        static let s200: UInt32 = 0xE7E5E4
        static let s300: UInt32 = 0xD6D3D1
        static let s400: UInt32 = 0xA8A29E
        static let s500: UInt32 = 0x78716C
        static let s600: UInt32 = 0x57534E
        static let s700: UInt32 = 0x44403C
        static let s800: UInt32 = 0x292524
        static let s900: UInt32 = 0x1C1917
        static let s950: UInt32 = 0x0C0A09
    }

    enum Red {
        static let s50: UInt32 = 0xFEF2F2
        static let s100: UInt32 = 0xFEE2E2
        static let s200: UInt32 = 0xFECACA
        static let s300: UInt32 = 0xFCA5A5
        static let s400: UInt32 = 0xF87171
        static let s500: UInt32 = 0xEF4444
        static let s600: UInt32 = 0xDC2626
        static let s700: UInt32 = 0xB91C1C
        static let s800: UInt32 = 0x991B1B
        static let s900: UInt32 = 0x7F1D1D
        static let s950: UInt32 = 0x450A0A
    }

    enum Orange {
        static let s50: UInt32 = 0xFFF7ED
        static let s100: UInt32 = 0xFFEDD5
        static let s200: UInt32 = 0xFED7AA
        static let s300: UInt32 = 0xFDBA74
        static let s400: UInt32 = 0xFB923C
        static let s500: UInt32 = 0xF97316
        static let s600: UInt32 = 0xEA580C
        static let s700: UInt32 = 0xC2410C
        static let s800: UInt32 = 0x9A3412
        static let s900: UInt32 = 0x7C2D12
        static let s950: UInt32 = 0x431407
    }

    enum Amber {
        static let s50: UInt32 = 0xFFFBEB
        static let s100: UInt32 = 0xFEF3C7
        static let s200: UInt32 = 0xFDE68A
        static let s300: UInt32 = 0xFCD34D
        static let s400: UInt32 = 0xFBBF24
        static let s500: UInt32 = 0xF59E0B
        static let s600: UInt32 = 0xD97706
        static let s700: UInt32 = 0xB45309
        static let s800: UInt32 = 0x92400E
        static let s900: UInt32 = 0x78350F
        static let s950: UInt32 = 0x451A03
    }

    enum Yellow {
        static let s50: UInt32 = 0xFEFCE8
        static let s100: UInt32 = 0xFEF9C3
        static let s200: UInt32 = 0xFEF08A
        static let s300: UInt32 = 0xFDE047
        static let s400: UInt32 = 0xFACC15
        static let s500: UInt32 = 0xEAB308
        static let s600: UInt32 = 0xCA8A04
        static let s700: UInt32 = 0xA16207
        static let s800: UInt32 = 0x854D0E
        static let s900: UInt32 = 0x713F12
        static let s950: UInt32 = 0x422006
    }

    enum Lime {
        static let s50: UInt32 = 0xF7FEE7
        static let s100: UInt32 = 0xECFCCB
        static let s200: UInt32 = 0xD9F99D
        static let s300: UInt32 = 0xBEF264
        static let s400: UInt32 = 0xA3E635
        static let s500: UInt32 = 0x84CC16
        static let s600: UInt32 = 0x65A30D
        static let s700: UInt32 = 0x4D7C0F
        static let s800: UInt32 = 0x3F6212
        static let s900: UInt32 = 0x365314
        static let s950: UInt32 = 0x1A2E05
    }

    enum Green {
        static let s50: UInt32 = 0xF0FDF4
        static let s100: UInt32 = 0xDCFCE7
        static let s200: UInt32 = 0xBBF7D0
        static let s300: UInt32 = 0x86EFAC
        static let s400: UInt32 = 0x4ADE80
        static let s500: UInt32 = 0x22C55E
        static let s600: UInt32 = 0x16A34A
        static let s700: UInt32 = 0x15803D
        static let s800: UInt32 = 0x166534
        static let s900: UInt32 = 0x14532D
        static let s950: UInt32 = 0x052E16
    }

    enum Emerald {
        static let s50: UInt32 = 0xECFDF5
        static let s100: UInt32 = 0xD1FAE5
        static let s200: UInt32 = 0xA7F3D0
        static let s300: UInt32 = 0x6EE7B7
        static let s400: UInt32 = 0x34D399
        static let s500: UInt32 = 0x10B981
        static let s600: UInt32 = 0x059669
        static let s700: UInt32 = 0x047857
        static let s800: UInt32 = 0x065F46
        static let s900: UInt32 = 0x064E3B
        static let s950: UInt32 = 0x022C22
    }

    enum Teal {
        static let s50: UInt32 = 0xF0FDFA
        static let s100: UInt32 = 0xCCFBF1
        static let s200: UInt32 = 0x99F6E4
        static let s300: UInt32 = 0x5EEAD4
        static let s400: UInt32 = 0x2DD4BF
        static let s500: UInt32 = 0x14B8A6
        static let s600: UInt32 = 0x0D9488
        static let s700: UInt32 = 0x0F766E
        static let s800: UInt32 = 0x115E59
        static let s900: UInt32 = 0x134E4A
        static let s950: UInt32 = 0x042F2E
    }

    enum Cyan {
        static let s50: UInt32 = 0xECFEFF
        static let s100: UInt32 = 0xCFFAFE
        static let s200: UInt32 = 0xA5F3FC
        static let s300: UInt32 = 0x67E8F9
        static let s400: UInt32 = 0x22D3EE
        static let s500: UInt32 = 0x06B6D4
        static let s600: UInt32 = 0x0891B2
        static let s700: UInt32 = 0x0E7490
        static let s800: UInt32 = 0x155E75
        static let s900: UInt32 = 0x164E63
        static let s950: UInt32 = 0x083344
    }

    enum Sky {
        static let s50: UInt32 = 0xF0F9FF
        static let s100: UInt32 = 0xE0F2FE
        static let s200: UInt32 = 0xBAE6FD
        static let s300: UInt32 = 0x7DD3FC
        static let s400: UInt32 = 0x38BDF8
        static let s500: UInt32 = 0x0EA5E9
        static let s600: UInt32 = 0x0284C7
        static let s700: UInt32 = 0x0369A1
        static let s800: UInt32 = 0x075985
        static let s900: UInt32 = 0x0C4A6E
        static let s950: UInt32 = 0x082F49
    }

    enum Blue {
        static let s50: UInt32 = 0xEFF6FF
        static let s100: UInt32 = 0xDBEAFE
        static let s200: UInt32 = 0xBFDBFE
        static let s300: UInt32 = 0x93C5FD
        static let s400: UInt32 = 0x60A5FA
        static let s500: UInt32 = 0x3B82F6
        static let s600: UInt32 = 0x2563EB
        static let s700: UInt32 = 0x1D4ED8
        static let s800: UInt32 = 0x1E40AF
        static let s900: UInt32 = 0x1E3A8A
        static let s950: UInt32 = 0x172554
    }

    enum Indigo {
        static let s50: UInt32 = 0xEEF2FF
        static let s100: UInt32 = 0xE0E7FF
        static let s200: UInt32 = 0xC7D2FE
        static let s300: UInt32 = 0xA5B4FC
        static let s400: UInt32 = 0x818CF8
        static let s500: UInt32 = 0x6366F1
        static let s600: UInt32 = 0x4F46E5
        static let s700: UInt32 = 0x4338CA
        static let s800: UInt32 = 0x3730A3
        static let s900: UInt32 = 0x312E81
        static let s950: UInt32 = 0x1E1B4B
    }

    enum Violet {
        static let s50: UInt32 = 0xF5F3FF
        static let s100: UInt32 = 0xEDE9FE
        static let s200: UInt32 = 0xDDD6FE
        static let s300: UInt32 = 0xC4B5FD
        static let s400: UInt32 = 0xA78BFA
        static let s500: UInt32 = 0x8B5CF6
        static let s600: UInt32 = 0x7C3AED
        static let s700: UInt32 = 0x6D28D9
        static let s800: UInt32 = 0x5B21B6
        static let s900: UInt32 = 0x4C1D95
        static let s950: UInt32 = 0x2E1065
    }

    enum Purple {
        static let s50: UInt32 = 0xFAF5FF
        static let s100: UInt32 = 0xF3E8FF
        static let s200: UInt32 = 0xE9D5FF
        static let s300: UInt32 = 0xD8B4FE
        static let s400: UInt32 = 0xC084FC
        static let s500: UInt32 = 0xA855F7
        static let s600: UInt32 = 0x9333EA
        static let s700: UInt32 = 0x7E22CE
        static let s800: UInt32 = 0x6B21A8
        static let s900: UInt32 = 0x581C87
        static let s950: UInt32 = 0x3B0764
    }

    enum Fuchsia {
        static let s50: UInt32 = 0xFDF4FF
        static let s100: UInt32 = 0xFAE8FF
        static let s200: UInt32 = 0xF5D0FE
        static let s300: UInt32 = 0xF0ABFC
        static let s400: UInt32 = 0xE879F9
        static let s500: UInt32 = 0xD946EF
        static let s600: UInt32 = 0xC026D3
        static let s700: UInt32 = 0xA21CAF
        static let s800: UInt32 = 0x86198F
        static let s900: UInt32 = 0x701A75
        static let s950: UInt32 = 0x4A044E
    }

    enum Pink {
        static let s50: UInt32 = 0xFDF2F8
        static let s100: UInt32 = 0xFCE7F3
        static let s200: UInt32 = 0xFBCFE8
        static let s300: UInt32 = 0xF9A8D4
        static let s400: UInt32 = 0xF472B6
        static let s500: UInt32 = 0xEC4899
        static let s600: UInt32 = 0xDB2777
        static let s700: UInt32 = 0xBE185D
        static let s800: UInt32 = 0x9D174D
        static let s900: UInt32 = 0x831843
        static let s950: UInt32 = 0x500724
    }

    enum Rose {
        static let s50: UInt32 = 0xFFF1F2
        static let s100: UInt32 = 0xFFE4E6
        static let s200: UInt32 = 0xFECDD3
        static let s300: UInt32 = 0xFDA4AF
        static let s400: UInt32 = 0xFB7185
        static let s500: UInt32 = 0xF43F5E
        static let s600: UInt32 = 0xE11D48
        static let s700: UInt32 = 0xBE123C
        static let s800: UInt32 = 0x9F1239
        static let s900: UInt32 = 0x881337
        static let s950: UInt32 = 0x4C0519
    }

    static func nsColor(_ rgb: UInt32) -> NSColor {
        NSColor(srgbRed: CGFloat((rgb >> 16) & 255) / 255,
                green: CGFloat((rgb >> 8) & 255) / 255,
                blue: CGFloat(rgb & 255) / 255,
                alpha: 1)
    }

    static func color(_ rgb: UInt32) -> Color {
        Color(nsColor: nsColor(rgb))
    }

    static func adaptiveNSColor(light: UInt32, dark: UInt32) -> NSColor {
        NSColor(name: nil) { appearance in
            appearance.bestMatch(from: [.aqua, .darkAqua]) == .darkAqua ? nsColor(dark) : nsColor(light)
        }
    }

    static func adaptive(light: UInt32, dark: UInt32) -> Color {
        Color(nsColor: adaptiveNSColor(light: light, dark: dark))
    }
}
