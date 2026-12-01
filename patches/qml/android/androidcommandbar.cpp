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
#include "androidcommandbar.h"

#include "types/uri.h"

#include <android/log.h>

#include "log.h"

using namespace mu::appshell;
using namespace muse;

AndroidCommandBar::AndroidCommandBar(QObject* parent)
    : QObject(parent), Contextable(muse::iocCtxForQmlObject(this))
{
}

void AndroidCommandBar::dispatch(const QString& commandCode)
{
    if (commandCode.isEmpty()) {
        return;
    }

    trace("dispatch " + commandCode);

    //! NOTE Commands registered for the UI (the aliases the toolbars use) are
    //! expected as a query; a bare Command only reaches API commands.
    commandDispatcher()->dispatch(rcommand::CommandQuery(muse::UriQuery(commandCode.toStdString())));
}

void AndroidCommandBar::trace(const QString& text)
{
    __android_log_print(ANDROID_LOG_INFO, "MSMENU", "%s", text.toUtf8().constData());
}

void AndroidCommandBar::openUri(const QString& uri)
{
    if (uri.isEmpty()) {
        return;
    }

    trace("open " + uri);

    interactive()->open(muse::Uri(uri.toStdString()));
}
