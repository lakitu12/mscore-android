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
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

pragma ComponentBehavior: Bound

import QtQuick
import QtQuick.Controls

import Muse.Ui
import Muse.UiComponents

import MuseScore.AppShell
import MuseScore.NotationScene

// Touch note pad.
//
// Desktop note input is keyboard driven: letters pick the pitch, digits pick the
// duration. A phone has neither, so the pad puts the pitch row first and keeps
// the duration and marking commands of the upstream toolbar in a scrolling
// second row.
//
//   row 1: C D E F G A B, plus rest
//   row 2: durations, dots, accidentals, ties, articulations, voices
Rectangle {
    id: root

    // Upstream NoteInputBarModel, owned by the editor
    property var model: null

    // The piano keyboard sits above the pad; this button toggles it.
    property bool keyboardVisible: false

    signal keyboardToggleRequested()

    implicitHeight: 88

    color: ui.theme.backgroundSecondaryColor

    readonly property int buttonSize: 42
    readonly property int rowHeight: 40
    readonly property int noteButtonWidth: 36

    Rectangle {
        anchors.left: parent.left
        anchors.right: parent.right
        anchors.top: parent.top

        height: 1

        color: ui.theme.strokeColor
    }

    Column {
        anchors.fill: parent
        anchors.leftMargin: 4
        anchors.rightMargin: 4
        anchors.topMargin: 3
        anchors.bottomMargin: 3

        spacing: 2

        // Pitch row. The commands append a note of the given name at the current
        // duration, which is exactly what the letters do on a desktop keyboard.
        Row {
            id: pitchRow

            spacing: 2

            Repeater {
                model: ["c", "d", "e", "f", "g", "a", "b"]

                delegate: FlatButton {
                    required property string modelData

                    width: root.noteButtonWidth
                    height: root.rowHeight

                    text: modelData.toUpperCase()

                    transparent: true

                    onClicked: shell.dispatch("command://notation/add-note/next-chord/" + modelData)
                }
            }

            FlatButton {
                width: root.noteButtonWidth
                height: root.rowHeight

                icon: IconCode.REST
                iconFont: ui.theme.toolbarIconsFont
                transparent: true

                toolTipTitle: qsTrc("notation", "Rest")

                // Enter, not toggle: on a phone the pad should insert a rest and
                // advance, the same as pressing the duration button twice does
                // not. Toggle-rest only arms the next note.
                onClicked: shell.dispatch("command://notation/enter-rest")
            }

            // The pitch row names seven notes; a keyboard adds the octave and
            // the black keys between them. The label is text because the icon
            // font has no key cap glyph that reads as a keyboard on a phone.
            FlatButton {
                width: 60
                height: root.rowHeight

                text: qsTrc("notation", "Keys")
                accentButton: root.keyboardVisible
                transparent: !root.keyboardVisible

                toolTipTitle: qsTrc("notation", "Piano keyboard")

                onClicked: root.keyboardToggleRequested()
            }
        }

        // Duration and marking commands, in the order the desktop toolbar uses.
        ListView {
            id: commandRow

            width: parent.width
            height: root.rowHeight

            orientation: Qt.Horizontal
            spacing: 2
            clip: true
            boundsBehavior: Flickable.StopAtBounds

            interactive: contentWidth > width

            model: root.model

            delegate: FlatButton {
                required property var item

                readonly property string section: Boolean(item) ? item.section : ""
                readonly property bool shown: Boolean(item) && section !== "0" && section !== ""

                width: shown ? root.rowHeight : 0
                height: root.rowHeight
                visible: shown

                enabled: Boolean(root.model) && root.model.isInputAllowed
                opacity: enabled ? 1 : ui.theme.itemOpacityDisabled

                icon: Boolean(item) ? item.icon : IconCode.NONE
                iconFont: ui.theme.toolbarIconsFont

                accentButton: Boolean(item) && item.checked
                transparent: !accentButton

                onClicked: {
                    if (Boolean(root.model) && Boolean(item)) {
                        root.model.handleMenuItem(item.id)
                    }
                }
            }
        }
    }

    // The duration row keeps more buttons than a phone can show; fade the last
    // few pixels so the cut is not mistaken for a broken button.
    Rectangle {
        anchors.right: parent.right
        anchors.top: commandRow.top
        anchors.bottom: commandRow.bottom

        width: 24

        visible: commandRow.contentWidth > commandRow.width

        gradient: Gradient {
            GradientStop { position: 0.0; color: "transparent" }
            GradientStop { position: 1.0; color: ui.theme.backgroundSecondaryColor }
        }
    }

    AndroidCommandBar {
        id: shell
    }
}