import SwiftUI

/// The mark of the device: a phone on its foot, with the eye of its camera.
enum PhoneMark {
    static func draw(center: CGPoint, radius: CGFloat, color: Color, in ink: inout Ink) {
        let half = radius * 0.55
        let body = CGPath(
            roundedRect: CGRect(x: center.x - half, y: center.y - radius, width: 2 * half, height: 2 * radius),
            cornerWidth: radius * 0.28, cornerHeight: radius * 0.28, transform: nil)
        ink.stroke(body, color, width: ink.theme.line.sigil)
        ink.circle(CGPoint(x: center.x, y: center.y - radius * 0.55), radius: radius * 0.2, fill: color)
    }
}
