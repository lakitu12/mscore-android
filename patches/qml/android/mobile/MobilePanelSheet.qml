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

import MuseScore.Palette
import MuseScore.PropertiesPanel
import MuseScore.InstrumentsScene

// Bottom sheet that hosts the three panels the desktop page keeps docked at
// the sides: palettes, properties and layout.
//
// The panels themselves are the upstream components; only the container is
// different. They are kept alive once loaded so switching tabs does not
// rebuild the palette tree.
Item {
    id: root

    property bool opened: false
    property int currentTab: 0
    property var notationView: null

    //! NOTE How much of the window the sheet covers. A portrait phone can
    //! spare two thirds for palettes, a landscape one cannot: there the sheet
    //! is dragged up while looking for a symbol and pushed back after.
    property real heightRatio: 0.64

    //! NOTE The engine's QML runs edge to edge on Android 15: while this
    //! sheet is open the native bottom bars are hidden and nativeBottomInset
    //! is the navigation bar alone, so the sheet keeps clear of it.
    property int bottomInset: 0

    // Set once the sheet has been opened, so the panels load lazily and stay
    // loaded afterwards.
    property bool everOpened: false

    signal closeRequested()

    anchors.fill: parent
    visible: root.opened
    z: 200

    onOpenedChanged: {
        if (root.opened) {
            root.everOpened = true
        }
    }

    function open(tab) {
        if (tab !== undefined) {
            root.currentTab = tab
        }
        root.opened = true
    }

    function close() {
        root.opened = false
        root.closeRequested()
    }

    // Dim the score
    Rectangle {
        anchors.fill: parent
        color: "#55000000"

        MouseArea {
            anchors.fill: parent
            onClicked: root.close()
        }
    }

    Rectangle {
        id: sheet

        anchors.left: parent.left
        anchors.right: parent.right
        anchors.bottom: parent.bottom
        anchors.bottomMargin: root.bottomInset

        height: Math.round(parent.height * root.heightRatio)

        color: ui.theme.backgroundPrimaryColor

        Rectangle {
            anchors.left: parent.left
            anchors.right: parent.right
            anchors.top: parent.top

            height: Math.max(1, ui.theme.borderWidth)
            color: ui.theme.strokeColor
        }

        // Grabber: drag it to resize the sheet, double tap to toggle between
        // the reading height and full height.
        Item {
            id: grabber

            anchors.horizontalCenter: parent.horizontalCenter
            anchors.top: parent.top

            width: 140
            height: 24

            Rectangle {
                anchors.centerIn: parent

                width: 36
                height: 4
                radius: 2

                color: ui.theme.strokeColor
            }

            MouseArea {
                anchors.fill: parent

                property real pressY: 0
                property real startRatio: 0

                onPressed: function(mouse) {
                    pressY = mouse.y
                    startRatio = root.heightRatio
                }

                onPositionChanged: function(mouse) {
                    if (!pressed) {
                        return
                    }

                    var delta = (pressY - mouse.y) / root.height
                    root.heightRatio = Math.max(0.35, Math.min(0.95, startRatio + delta))
                }

                onDoubleClicked: {
                    root.heightRatio = root.heightRatio > 0.8 ? 0.64 : 0.95
                }
            }
        }

        RowLayout {
            id: tabRow

            anchors.left: parent.left
            anchors.right: parent.right
            anchors.top: grabber.bottom
            anchors.leftMargin: 4
            anchors.rightMargin: 4

            height: 40

            spacing: 2

            FlatButton {
                Layout.fillWidth: true
                Layout.preferredHeight: 40

                text: qsTrc("appshell", "Palettes")
                accentButton: root.currentTab === 0
                transparent: root.currentTab !== 0

                onClicked: root.currentTab = 0
            }

            FlatButton {
                Layout.fillWidth: true
                Layout.preferredHeight: 40

                text: qsTrc("appshell", "Properties")
                accentButton: root.currentTab === 1
                transparent: root.currentTab !== 1

                onClicked: root.currentTab = 1
            }

            FlatButton {
                Layout.fillWidth: true
                Layout.preferredHeight: 40

                text: qsTrc("appshell", "Layout")
                accentButton: root.currentTab === 2
                transparent: root.currentTab !== 2

                onClicked: root.currentTab = 2
            }

            FlatButton {
                Layout.preferredWidth: 40
                Layout.preferredHeight: 40

                icon: root.heightRatio > 0.8 ? IconCode.ARROW_DOWN : IconCode.ARROW_UP
                iconFont: ui.theme.toolbarIconsFont
                transparent: true

                toolTipTitle: root.heightRatio > 0.8 ? qsTrc("appshell", "Shrink panel")
                                                      : qsTrc("appshell", "Expand panel")

                onClicked: {
                    root.heightRatio = root.heightRatio > 0.8 ? 0.64 : 0.95
                }
            }

            FlatButton {
                Layout.preferredWidth: 40
                Layout.preferredHeight: 40

                icon: IconCode.CLOSE_X_ROUNDED
                iconFont: ui.theme.toolbarIconsFont
                transparent: true

                onClicked: root.close()
            }
        }

        Rectangle {
            anchors.left: parent.left
            anchors.right: parent.right
            anchors.top: tabRow.bottom

            height: 1

            color: ui.theme.strokeColor
        }

        Item {
            id: contentArea

            anchors.left: parent.left
            anchors.right: parent.right
            anchors.top: tabRow.bottom
            anchors.bottom: parent.bottom

            Loader {
                id: palettesLoader

                anchors.fill: parent
                anchors.margins: 4

                active: root.everOpened
                visible: root.currentTab === 0

                sourceComponent: PalettesPanel {}
            }

            Loader {
                id: propertiesLoader

                anchors.fill: parent
                anchors.margins: 4

                active: root.everOpened
                visible: root.currentTab === 1

                sourceComponent: PropertiesPanel {
                    notationView: root.notationView
                }
            }

            Loader {
                id: layoutLoader

                anchors.fill: parent
                anchors.margins: 4

                active: root.everOpened
                visible: root.currentTab === 2

                sourceComponent: LayoutPanel {}
            }
        }
    }
}
