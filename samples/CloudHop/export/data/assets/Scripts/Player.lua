-- Cloud Hop. The same script runs in Play and in the exported game.
local score = 0
local grounded = false
local grace = 0

function update(dt)
    local dx = 0
    if held('left') then dx = dx - 1 end
    if held('right') then dx = dx + 1 end
    if dx ~= 0 then face(dx) end
    local vy = velocityY()
    grounded = ray(0, -44) ~= 0 and vy <= 1
    if grounded then grace = 0.10 else grace = grace - dt end
    if pressed('jump') and grace > 0 then
        vy = 468
        grace = 0
        play('Audio/Jump.wav')
    end
    velocity(dx * 242, vy)
    if y() < -315 then scene('Sky Meadow') end
end

function collision(id, began)
    if not began then return end
    if name(id) == 'Gold Coin' then
        destroy(id)
        play('Audio/Pickup.wav')
        score = score + 1
        text(20, 'COINS    ' .. score .. ' / 5')
    end
    if name(id) == 'Checkpoint' then scene('Summit') end
end
