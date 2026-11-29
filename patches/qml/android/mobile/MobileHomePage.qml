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

import Muse.Ui
import Muse.Dock

import MuseScore.AppShell

// Touch home page. Same uri and the same scores page as the desktop home page,
// without the docked side menu.
DockPage {
    id: root

    objectName: "Home"
    uri: "musescore://home"

    //! NOTE Only the scores section exists in the touch build, so page params
    //! (musescore://home?section=learn and friends) are ignored.

    mainToolBars: []
    toolBars: []
    panels: []

    central: MobileHomeContent {}
}