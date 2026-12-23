/*
 * The Compukters Developers
 * Copyright 2026 Vsevolod Petrov (lazyhat)
 * Licensed under the Apache License, Version 2.0.
 */

package create.display

import ru.lazyhat.compukters.api.contracts.GuestCall
import ru.lazyhat.compukters.api.contracts.GuestService
import ru.lazyhat.compukters.api.contracts.MaxLength

/** One line published by this computer to Create Display Links attached to it. */
@GuestService
interface DisplayLink {
    /** Replace the published line. An empty string clears it on the next link refresh. */
    @GuestCall
    fun setText(@MaxLength(256) text: String): Unit
}
