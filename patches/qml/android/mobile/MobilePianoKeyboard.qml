/*
 * SPDX-License-Identifier: GPL-3.0-only
 * MuseScore-Studio-CLA-applies
 *
 * MuseScore Studio
 * Music Composition & Notation
 *
 * Copyright (C) 2026 MuseScore Limited and others
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License version 3 as
 * published by the Free Software Foundation.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

import QtQuick
import QtQuick.Window

import Muse.Ui
import MuseScore.NotationScene

// Piano keyboard that sits between the score and the note pad while note input
// is on.
//
// The panel itself is the upstream component the desktop docks at the bottom of
// the window: pressed keys go through the same controller, so they enter notes
// exactly like the letters do on a desktop keyboard. The desktop shows all 88
// keys because its dock is as wide as a monitor; a phone gets two octaves from
// middle C, and the panel's own scrollbar reaches the rest.
Item {
    id: root

    //! NOTE A portrait phone is 392dp wide. Fifteen white keys at the desktop
    //! 30dp need 480dp, which does not fit and the keyboard does not scroll by
    //! dragging (a drag plays notes). Three quarters of the desktop key width
    //! fits two octaves into a portrait screen. A landscape phone is wide
    //! enough for the full width but only about 396dp tall, so the keys keep
    //! their width and drop to one finger height.
    readonly property bool wide: Window.width > Window.height

    implicitHeight: root.wide ? 96 : 112

    // C3..C5: two octaves from middle C, the range most melody writing uses.
    readonly property int numberOfKeys: 25

    readonly property real keyWidthScaling: root.wide ? 1.0 : 0.75

    Rectangle {
        anchors.fill: parent

        color: ui.theme.backgroundSecondaryColor
    }

    Rectangle {
        anchors.left: parent.left
        anchors.right: parent.right
        anchors.top: parent.top

        height: 1

        color: ui.theme.strokeColor
    }

    PianoKeyboardPanel {
        anchors.fill: parent
        anchors.margins: 4

        forcedNumberOfKeys: root.numberOfKeys
        forcedKeyWidthScaling: root.keyWidthScaling
    }
}
