package com.example.companion2

import org.json.JSONObject

// Which parts it has and may use (Settings, or a stand-in for the tests)
interface Abilities {
    val peopleOn: Boolean
    val neckOn: Boolean
    val screenLookOn: Boolean
    val screenBackCamera: Boolean
}

// Things it does rather than answers: sleeping, focus sessions, turning its head, its volume.
// `act` does them (MainActivity.voiceCommand), by name.
internal fun bodyTools(
    abilities: Abilities,
    act: (String, JSONObject) -> Unit,
    presence: () -> String,          // whether it can see them right now, in words
    seesThem: () -> Boolean,
    chatWithOrbit: (String) -> String?  // topic → what happened, or null if it can't
): List<VoiceTool> {
    fun action(declaration: JSONObject, offered: () -> Boolean = { true }) =
        VoiceTool(declaration, offered = offered) { args ->
            act(declaration.getString("name"), args)
            null
        }

    val canAim = { abilities.neckOn && abilities.screenLookOn }

    return listOf(
        // Can it see them right now? (face tracking, no photo)
        VoiceTool(
            declare(
                "check_view",
                "Whether you can see the person right now (from your face tracking; no photo is taken). " +
                    "Use it before saying you can or can't see them (\"can you see me?\", \"am I in view?\"). " +
                    "Never guess. To see what's actually there, use look.",
                waits = true
            )
        ) { presence() },
        VoiceTool(
            declare(
                "talk_to_orbit",
                "Start a short, playful 2-to-4 turn chat with another Orbit on the same Wi-Fi (when they say " +
                    "\"talk to the other Orbit\", \"say hi to Orby\", or \"chat with each other\").",
                "topic" to input("string", "Optional short topic or greeting (or empty)."),
                waits = true
            )
        ) { args -> chatWithOrbit(args.optString("topic")) ?: "Nearby Orbit chat isn't available." },
        action(
            declare(
                "go_to_sleep",
                "Go to sleep when the person asks you to or says goodnight (eyes closed, microphone " +
                    "off; you wake up by yourself when you see them come back). Say a short goodnight first."
            )
        ),
        action(
            declare(
                "privacy_mode",
                "Go into privacy mode, with the camera and microphone fully off until they " +
                    "double-tap you, when they ask for privacy or to stop watching and listening. " +
                    "Say a short, understanding goodbye first."
            )
        ),
        action(
            declare(
                "end_conversation",
                "Stop listening when the person says goodbye or that they're done talking. " +
                    "Say a short goodbye first."
            )
        ),
        action(
            declare(
                "change_volume", "Make your voice louder or quieter when asked.",
                "direction" to input("string", "\"up\" for louder or \"down\" for quieter.")
            )
        ),
        action(
            declare(
                "start_focus",
                "Start a focus session when they want to concentrate (\"help me focus for 25 " +
                    "minutes\"): you go calm and quiet, a ring drains around your eye, and you " +
                    "celebrate when it ends. Default 25 minutes.",
                "minutes" to input("number", "How long, in minutes.")
            )
        ),
        action(declare("stop_focus", "End the focus session early when they ask.")),
        action(
            declare(
                "meet_person",
                "Learn someone's face so you'll know them next time, when they introduce " +
                    "themselves or someone (\"this is Sarah\"). They should be in front of you.",
                "name" to input("string", "Their name.")
            ),
            offered = { abilities.peopleOn }
        ),
        // Turning the head when asked (with the neck). Answered once the head has got there, so a
        // "look" right after sees the new view.
        VoiceTool(
            declare(
                "turn_head",
                "Turn your head when they ask you to look somewhere: \"look to your left\", \"look up a " +
                    "bit\", \"turn right\", \"look over there by the window\" (if you don't know which way, " +
                    "ask). Left and right are as THEY see you: \"your left\" is THEIR right. You hold the " +
                    "pose about 30 seconds, then go back to watching them; \"look at me\" / \"face me\" = direction me " +
                    "(if you can't see them, you look for them first). " +
                    "If they want you to see or describe what's there, call look afterwards.",
                "direction" to input("string", options = listOf("left", "right", "up", "down", "me")),
                "amount" to input(
                    "string", "little ≈ 10°, more ≈ 25° (default), far = as far as you can",
                    options = listOf("little", "more", "far")
                ),
                optional = setOf("amount"),
                waits = true
            ),
            slow = true,
            offered = { abilities.neckOn }
        ) { args ->
            act("turn_head", args)
            Thread.sleep(1200)
            if (args.optString("direction") == "me") {
                // It may have to look for them: wait up to 8 more seconds
                var waited = 0
                while (!seesThem() && waited < 8000) {
                    Thread.sleep(250)
                    waited += 250
                }
                if (seesThem()) "You found them: you're facing them now." else
                    "You looked around but can't see them. Say so, and ask them to step in front of you or say where they are."
            } else {
                "Done, you're looking to their ${args.optString("direction")}. Say a word at most."
            }
        },
        // Finding the computer screen and fine-tuning where it is (with the neck)
        action(
            declare(
                "find_screen",
                "Look around for the person's computer screen, when they ask you to find it (or " +
                    "you need to and haven't yet). It takes about a minute; say you'll have a " +
                    "look, and you'll be told when you've found it."
            ),
            offered = canAim
        ),
        action(
            declare(
                "aim_screen",
                "Turn your head a little while they guide you onto their computer screen: " +
                    "\"a bit left\", \"more right\", \"up\", \"down\". Left and right are as THEY see you." +
                    if (abilities.screenBackCamera) " You look at the screen with the camera on the BACK of " +
                        "your head, so they're steering where the back of your head points: pass on " +
                        "the direction exactly as they say it." else "",
                "direction" to input("string", options = listOf("left", "right", "up", "down")),
                "amount" to input("string", options = listOf("little", "more")),
                optional = setOf("amount")
            ),
            offered = canAim
        ),
        action(
            declare(
                "save_screen_spot",
                "Remember where their screen is, when they say you're pointing at it (\"perfect\", \"that's it\")."
            ),
            offered = canAim
        )
    )
}
