const User = require('../models/User');
const EmergencyRequest = require('../models/EmergencyRequest');
const EmergencyResponse = require('../models/EmergencyResponse');
const ChatMessage = require('../models/ChatMessage');
const DeviceToken = require('../models/DeviceToken');
const notificationService = require('./notificationService');

/**
 * Handles cascading actions when a user account is suspended, blocked, or deleted.
 * Preserves historical referential integrity (no orphaned references).
 *
 * @param {string|Object} userId - The user ID being modified
 * @param {string} newStatus - 'SUSPENDED', 'BLOCKED', 'DELETED', or 'ACTIVE'
 * @param {string} reason - Administrative or user-stated reason
 * @param {Object} actor - The user performing the action
 */
async function handleUserLifecycleChange(userId, newStatus, reason = '', actor = null) {
  const user = await User.findById(userId);
  if (!user) return null;

  const previousStatus = user.accountStatus;
  const originalEmail = user.email || '';
  const isDeactivating = ['SUSPENDED', 'BLOCKED', 'DELETED'].includes(newStatus);
  const effectiveReason = reason || 'System Lifecycle Action';

  if (isDeactivating) {
    // 1. Invalidate availability, FCM tokens, and DeviceToken documents
    user.isAvailable = false;
    user.fcmToken = null;
    user.fcmTokens = [];
    if (newStatus === 'DELETED') {
      user.accountStatus = 'BLOCKED';
      user.isDeleted = true;
    } else {
      user.accountStatus = newStatus;
    }
    await user.save();
    await DeviceToken.deleteMany({ userId: user._id });

    // 2. Cascade: User as Requester (All open active emergencies created by this user)
    const requesterQuery = [{ requester: user._id }];
    if (originalEmail) {
      requesterQuery.push({ postedBy: new RegExp(`^${originalEmail.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')}$`, 'i') });
    }
    const activeEmergencies = await EmergencyRequest.find({
      $or: requesterQuery,
      status: { $nin: ['COMPLETED', 'CANCELLED', 'EXPIRED', 'FULFILLED', 'DONATION_COMPLETED'] }
    });

    const affectedDonorIds = new Set();

    for (const emergency of activeEmergencies) {
      emergency.status = 'CANCELLED';
      emergency.cancelledAt = new Date();
      emergency.cancelledBy = actor ? actor._id : user._id;
      emergency.cancelledByRole = actor && actor.role === 'ADMIN' ? 'ADMIN' : 'SYSTEM';
      emergency.cancelledReason = `Requester account ${newStatus.toLowerCase()} (${effectiveReason})`;
      await emergency.save();

      // Cancel ALL active donor responses attached to this emergency (including ARRIVED)
      const responses = await EmergencyResponse.find({
        $or: [{ requestId: emergency._id }, { emergencyRequestId: emergency._id }],
        status: { $in: ['NOTIFIED', 'VIEWED', 'ACCEPTED', 'TRAVELLING', 'ARRIVED'] }
      });

      for (const resp of responses) {
        const wasCommitted = ['ACCEPTED', 'TRAVELLING', 'ARRIVED'].includes(resp.status);
        resp.status = 'CANCELLED';
        resp.cancelledAt = new Date();
        resp.cancellationReason = `Emergency revoked: Requester account ${newStatus.toLowerCase()}`;
        await resp.save();

        if (resp.donorId) {
          // Restore donor availability immediately with zero penalty
          await User.findByIdAndUpdate(resp.donorId, { isAvailable: true });
          if (wasCommitted) {
            affectedDonorIds.add(String(resp.donorId));
            // Notify responding/en-route/arrived donor immediately via In-App + FCM
            await notificationService.sendToUser(resp.donorId, {
              title: '⚠️ Emergency Request Cancelled',
              body: `The blood request for ${emergency.patientName || 'this patient'} at ${emergency.hospital || 'the hospital'} was cancelled (requester account ${newStatus.toLowerCase()}). Your availability has been restored.`,
              notificationType: 'EMERGENCY_CANCELLED',
              collapseKey: `emergency_${emergency._id}`,
              data: {
                requestId: emergency._id.toString(),
                emergencyId: emergency._id.toString(),
                status: 'CANCELLED'
              }
            });
          }
        }
      }

      // Broadcast termination event into coordination chat
      await ChatMessage.create({
        emergencyRequestId: emergency._id,
        senderId: actor ? actor._id : user._id,
        senderName: 'LifeShare Administration',
        senderRole: 'ADMIN',
        messageType: 'STATUS_CHANGE',
        messageText: `⚠️ Emergency coordination closed: Requester account ${newStatus.toLowerCase()}. Active donor dispatches cancelled and availability restored.`
      });

      // Alert hospital coordinators for the same hospital (if linked)
      if (emergency.hospitalId) {
        const coordinators = await User.find({
          role: 'COORDINATOR',
          hospitalId: emergency.hospitalId,
          isDeleted: { $ne: true },
          accountStatus: 'ACTIVE',
          _id: { $ne: user._id }
        }).select('_id');
        for (const coord of coordinators) {
          await notificationService.sendToUser(coord._id, {
            title: '⚠️ Hospital SOS Cancelled',
            body: `SOS for ${emergency.patientName || 'patient'} (${emergency.bloodGroup}) was auto-cancelled because requester account was ${newStatus.toLowerCase()}.`,
            notificationType: 'EMERGENCY_CANCELLED',
            collapseKey: `emergency_${emergency._id}`,
            data: {
              requestId: emergency._id.toString(),
              emergencyId: emergency._id.toString(),
              status: 'CANCELLED'
            }
          });
        }
      }
    }

    // 3. Cascade: User as Responding Donor (All active responses including ARRIVED)
    const activeDonorResponses = await EmergencyResponse.find({
      donorId: user._id,
      status: { $in: ['NOTIFIED', 'VIEWED', 'ACCEPTED', 'TRAVELLING', 'ARRIVED'] }
    });

    for (const resp of activeDonorResponses) {
      const wasCommitted = ['ACCEPTED', 'TRAVELLING', 'ARRIVED'].includes(resp.status);
      resp.status = 'CANCELLED';
      resp.cancelledAt = new Date();
      resp.cancellationReason = `Donor account ${newStatus.toLowerCase()}`;
      await resp.save();

      if (!wasCommitted) continue;

      // Look up parent emergency request
      const parentId = resp.requestId || resp.emergencyRequestId;
      const parentEmergency = await EmergencyRequest.findById(parentId);
      if (parentEmergency && !['COMPLETED', 'CANCELLED', 'EXPIRED', 'FULFILLED', 'DONATION_COMPLETED'].includes(parentEmergency.status)) {
        // Recompute acceptedCount accurately
        const remainingAccepted = await EmergencyResponse.countDocuments({
          $or: [{ requestId: parentEmergency._id }, { emergencyRequestId: parentEmergency._id }],
          status: { $in: ['ACCEPTED', 'TRAVELLING', 'ARRIVED'] }
        });
        parentEmergency.acceptedCount = remainingAccepted;
        if (remainingAccepted === 0 && (parentEmergency.unitsFulfilled || 0) === 0) {
          parentEmergency.status = 'SEARCHING';
        }
        await parentEmergency.save();

        // Broadcast in coordination chat
        await ChatMessage.create({
          emergencyRequestId: parentEmergency._id,
          senderId: actor ? actor._id : user._id,
          senderName: 'LifeShare Administration',
          senderRole: 'ADMIN',
          messageType: 'STATUS_CHANGE',
          messageText: `⚠️ Responding donor (${user.name || 'Volunteer'}) is no longer available (Account ${newStatus.toLowerCase()}). Search continues for remaining units.`
        });

        // Notify requester
        if (parentEmergency.requester && String(parentEmergency.requester) !== String(user._id)) {
          await notificationService.sendToUser(parentEmergency.requester, {
            title: '⚠️ Donor Unavailable',
            body: `A responding donor for ${parentEmergency.patientName || 'your request'} is no longer available. Your SOS remains active for new donors.`,
            notificationType: 'EMERGENCY_REQUEST',
            collapseKey: `emergency_${parentEmergency._id}`,
            data: {
              requestId: parentEmergency._id.toString(),
              emergencyId: parentEmergency._id.toString(),
              status: parentEmergency.status
            }
          });
        }

        // Notify hospital coordinators
        if (parentEmergency.hospitalId) {
          const coordinators = await User.find({
            role: 'COORDINATOR',
            hospitalId: parentEmergency.hospitalId,
            isDeleted: { $ne: true },
            accountStatus: 'ACTIVE',
            _id: { $ne: user._id }
          }).select('_id');
          for (const coord of coordinators) {
            await notificationService.sendToUser(coord._id, {
              title: '⚠️ Responding Donor Dropped',
              body: `A donor for ${parentEmergency.patientName || 'patient'} (${parentEmergency.bloodGroup}) is no longer available (account ${newStatus.toLowerCase()}).`,
              notificationType: 'COORDINATOR_ALERT',
              collapseKey: `emergency_${parentEmergency._id}`,
              data: {
                requestId: parentEmergency._id.toString(),
                emergencyId: parentEmergency._id.toString(),
                status: parentEmergency.status
              }
            });
          }
        }
      }
    }
  } else if (newStatus === 'ACTIVE') {
    user.accountStatus = 'ACTIVE';
    user.isDeleted = false;
    await user.save();
  }

  return {
    userId: user._id,
    previousStatus,
    newStatus,
    reason: effectiveReason
  };
}

module.exports = {
  handleUserLifecycleChange
};
