pragma Singleton
import QtQuick

// Sistema visual oscuro (macOS Sonoma / KDE Connect Breeze): vidrio translúcido,
// jerarquía por contraste de texto, iconos monocromos y color solo para estado.
QtObject {
    // Texto
    readonly property color ink:       "#F5F5F7"
    readonly property color ink2:      Qt.rgba(1, 1, 1, 0.62)
    readonly property color ink3:      Qt.rgba(1, 1, 1, 0.38)
    readonly property color ink4:      Qt.rgba(1, 1, 1, 0.20)

    // Superficies translúcidas (picom aplica el blur detrás)
    readonly property color glass:     Qt.rgba(0.055, 0.058, 0.070, 0.56)
    readonly property color glassHi:   Qt.rgba(1, 1, 1, 0.065)
    readonly property color sideBg:    Qt.rgba(0.0, 0.0, 0.0, 0.24)
    readonly property color card:      Qt.rgba(1, 1, 1, 0.048)
    readonly property color cardHover: Qt.rgba(1, 1, 1, 0.080)
    readonly property color cardHot:   Qt.rgba(1, 1, 1, 0.130)
    readonly property color iconBg:    Qt.rgba(1, 1, 1, 0.065)
    readonly property color track:     Qt.rgba(1, 1, 1, 0.16)

    // Bordes casi invisibles (1 px)
    readonly property color hair:      Qt.rgba(1, 1, 1, 0.075)
    readonly property color hair2:     Qt.rgba(1, 1, 1, 0.12)

    // Color semántico (solo para estado y selección)
    readonly property color accent:    "#0A84FF"
    readonly property color selBg:     Qt.rgba(0.039, 0.518, 1.0, 0.22)
    readonly property color selBorder: Qt.rgba(0.039, 0.518, 1.0, 0.34)
    readonly property color red:       "#FF453A"
    readonly property color green:     "#30D158"
    readonly property color orange:    "#FF9F0A"

    // Tipografía: Inter para UI, JetBrainsMono para glifos/datos técnicos, Doto para números efímeros
    readonly property string fontUi:   "Inter"
    readonly property string fontMono: "JetBrainsMono Nerd Font"
    readonly property string fontIcon: "JetBrainsMono Nerd Font"
    readonly property string font:     "JetBrainsMono Nerd Font"   // compat con Icon.qml
    readonly property string fontDot:  "Doto"

    // Escala tipográfica
    readonly property int fsMicro:   10
    readonly property int fsSection: 11
    readonly property int fsSmall:   12
    readonly property int fsBody:    13
    readonly property int fsRow:     14
    readonly property int fsHeading: 16
    readonly property int fsTitle:   28

    // Radios coherentes
    readonly property int rPanel:   20
    readonly property int rCard:    13
    readonly property int rControl: 9
    readonly property int rIcon:    8
    readonly property int rPill:    999

    // Espaciados (múltiplos de 4/8)
    readonly property int s1: 4
    readonly property int s2: 8
    readonly property int s3: 12
    readonly property int s4: 16
    readonly property int s5: 24
    readonly property int s6: 32

    // Duraciones cortas (compatibles con backend software)
    readonly property int dHover: 100
    readonly property int dFade:  160

    function alpha(c, a) { return Qt.rgba(c.r, c.g, c.b, a) }
    function battColor(v) { return v < 0 ? ink3 : v <= 20 ? red : v <= 35 ? orange : green }
}
