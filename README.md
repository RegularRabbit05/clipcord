# Clipcord
Clipcord is an automatic voice clipping Discord bot <br>
Set up the [ENV flags](https://github.com/RegularRabbit05/clipcord/wiki/Available-ENV-flags) and provide it with one or more Discord bot tokens. <br>
The bot will automatically clip the voice chat last X seconds (and the following Y seconds) and send them to a predetermined clip channel. <br>
A clip will be created when a specified average volume is detected for a couple of seconds or when the clipping command is sent in chat. <br>
A soundboard is played when the clip starts recording <br>
Clips are sent as voice messages so they can be easily played on phones.
<br> <br>
Discord allows bots to join only 1 voice channel at a time, so provide it with multiple tokens to have more than one bot running for your server in case you have more voice channels. <br>
**Only ever run one instance of this program (with multiple bots)**, they will automatically decide which channels to join when there are people inside and no more than a bot will join at once.

If you'd like to set up voice recognition set up the voice model path in the ENV variable and get a copy of [this](https://github.com/RegularRabbit05/clipcord-voicemodel) or mount it in Docker