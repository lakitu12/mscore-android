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
import QtQuick.Layouts

import Muse.Ui
import Muse.UiComponents

import MuseScore.AppShell
import MuseScore.Playback

// Always-visible bottom bar of the editor: playback controls on the left, the
// note input switch on the right.
//
// The desktop page keeps the playback controls in a dock toolbar above the
// score; on a phone the transport belongs at the bottom, inside thumb reach.
Rectangle {
    id: root

    property bool noteInputActive: false

    implicitHeight: 44

    color: ui.theme.backgroundPrimaryColor

    Rectangle {
        anchors.left: parent.left
        anchors.right: parent.right
        anchors.top: parent.top

        height: 1

        color: ui.theme.strokeColor
    }

    RowLayout {
        anchors.fill: parent
        anchors.leftMargin: 2
        anchors.rightMargin: 4

        spacing: 0

        PlaybackToolBar {
            Layout.fillHeight: true

            //! NOTE The phone bar is about 350dp wide: dropping the measure and
            //! beat fields keeps the tempo next to the note input button instead
            //! of under it.
            compact: root.width < 520

            clip: true
        }

        Item {
            Layout.fillWidth: true
        }

        FlatButton {
            Layout.preferredWidth: 44
            Layout.preferredHeight: 40

            icon: IconCode.EDIT
            iconFont: ui.theme.toolbarIconsFont

            accentButton: root.noteInputActive
            transparent: !root.noteInputActive

            toolTipTitle: qsTrc("appshell", "Note input")

            onClicked: shell.dispatch("command://notation/toggle-note-input/default")
        }
    }

    AndroidCommandBar {
        id: shell
    }
}