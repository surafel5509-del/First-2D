# Tank Command template

Choose **Tank Command** from New Project. The template includes a scrolling 1,920 × 1,080 top-down arena, original bundled tank/base/shell pixel art, four pursuing raiders, bunker collision, a command-base objective, a beacon, a cache, point lights and an editable Lua mission script. The preview and exported player share the same fixed-step combat implementation.

Move with WASD or the on-screen arrows. Aim in the last movement direction and hold **Ctrl** or the on-screen **FIRE** control to shoot. Shells collide with bunkers and hostile tanks. Raiders pursue the player and fire back; contact and hostile fire cost one of three lives and respawn at the spawn point with brief invulnerability. Clear the raiders before reaching the base. The ammo cache uses the standard pickup effect and the beacon saves a respawn point.

The scene can be edited like other projects: rearrange tanks and bunkers, change world bounds/camera, edit the Lua mission callbacks, and use the hierarchy's point-light tool. Tank-specific enemies are regular Hazard-role objects in a scene with `world.tankShooter` enabled. Keep the player, enemy, base, and collision object roles intact for the built-in mission rules.
