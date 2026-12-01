import crypto from "node:crypto";
import {
  AdminAddUserToGroupCommand,
  AdminConfirmSignUpCommand,
  AdminCreateUserCommand,
  AdminLinkProviderForUserCommand,
  AdminSetUserPasswordCommand,
  AdminUpdateUserAttributesCommand,
  CognitoIdentityProviderClient,
  ListUsersCommand,
} from "@aws-sdk/client-cognito-identity-provider";

const cognitoClient = new CognitoIdentityProviderClient({});

const DEFAULT_GROUP_NAME = process.env.DEFAULT_GROUP_NAME || "USER";

// Cognito event.userName uses lowercased IdP prefix (e.g. "google_123", "kakao_456"),
// whereas AdminLinkProviderForUser requires the exact case-sensitive IdP name configured in Cognito.
const PROVIDER_NAME_MAP = {
  google: "Google",
  kakao: "Kakao",
};

export const handler = async (event) => {
  if (event.triggerSource !== "PreSignUp_ExternalProvider") {
    return event;
  }

  const userPoolId = event.userPoolId;
  const userAttributes = event.request?.userAttributes ?? {};
  const email = userAttributes.email?.trim();

  if (!email) {
    console.warn("PreSignUp_ExternalProvider triggered without email attribute; skipping account link.", {
      userName: event.userName,
    });
    return event;
  }

  const parsedIdentity = parseExternalUserName(event.userName);
  if (!parsedIdentity) {
    console.warn("Unable to parse external provider identity from event.userName; skipping account link.", {
      userName: event.userName,
    });
    return event;
  }

  const { providerName, providerUserId } = parsedIdentity;
  const displayName = resolveDisplayName(userAttributes, email);

  let nativeUser = await findNativeUserByEmail(userPoolId, email);

  if (nativeUser) {
    console.info("Found existing native Cognito user for email; linking external provider.", {
      email,
      providerName,
      nativeUsername: nativeUser.Username,
    });
    await ensureNativeUserReadyForLinking(userPoolId, nativeUser);
  } else {
    console.info("No native Cognito user found for email; creating native user before linking.", {
      email,
      providerName,
    });
    nativeUser = await createNativeUser(userPoolId, email, displayName);
  }

  await linkProviderToNativeUser(userPoolId, nativeUser.Username, providerName, providerUserId);

  return event;
};

function parseExternalUserName(userName) {
  if (!userName || typeof userName !== "string") {
    return null;
  }
  const separatorIndex = userName.indexOf("_");
  if (separatorIndex <= 0 || separatorIndex === userName.length - 1) {
    return null;
  }
  const rawProvider = userName.slice(0, separatorIndex);
  const providerUserId = userName.slice(separatorIndex + 1);
  const providerName = PROVIDER_NAME_MAP[rawProvider.toLowerCase()] || rawProvider;
  return { providerName, providerUserId };
}

function resolveDisplayName(userAttributes, email) {
  const candidates = [
    userAttributes.name,
    userAttributes.nickname,
    userAttributes.preferred_username,
    userAttributes.given_name,
  ];
  for (const candidate of candidates) {
    if (typeof candidate === "string" && candidate.trim().length > 0) {
      return candidate.trim();
    }
  }
  const atIndex = email.indexOf("@");
  return atIndex > 0 ? email.substring(0, atIndex) : email;
}

async function findNativeUserByEmail(userPoolId, email) {
  const escapedEmail = email.replace(/\\/g, "\\\\").replace(/"/g, '\\"');
  const response = await cognitoClient.send(
    new ListUsersCommand({
      UserPoolId: userPoolId,
      Filter: `email = "${escapedEmail}"`,
    })
  );

  const users = response.Users ?? [];
  return users.find((user) => user.UserStatus !== "EXTERNAL_PROVIDER") ?? null;
}

async function ensureNativeUserReadyForLinking(userPoolId, nativeUser) {
  const username = nativeUser.Username;

  if (nativeUser.UserStatus === "UNCONFIRMED") {
    await cognitoClient.send(
      new AdminConfirmSignUpCommand({
        UserPoolId: userPoolId,
        Username: username,
      })
    );
  } else if (nativeUser.UserStatus === "FORCE_CHANGE_PASSWORD") {
    await cognitoClient.send(
      new AdminSetUserPasswordCommand({
        UserPoolId: userPoolId,
        Username: username,
        Password: generateRandomPassword(),
        Permanent: true,
      })
    );
  }

  const emailVerifiedAttr = (nativeUser.Attributes ?? []).find((attr) => attr.Name === "email_verified");
  if (emailVerifiedAttr?.Value !== "true") {
    await cognitoClient.send(
      new AdminUpdateUserAttributesCommand({
        UserPoolId: userPoolId,
        Username: username,
        UserAttributes: [{ Name: "email_verified", Value: "true" }],
      })
    );
  }
}

async function createNativeUser(userPoolId, email, displayName) {
  let createdUser;
  try {
    const createResponse = await cognitoClient.send(
      new AdminCreateUserCommand({
        UserPoolId: userPoolId,
        Username: email,
        MessageAction: "SUPPRESS",
        UserAttributes: [
          { Name: "email", Value: email },
          { Name: "email_verified", Value: "true" },
          { Name: "name", Value: displayName },
        ],
      })
    );
    createdUser = createResponse.User;
  } catch (err) {
    if (err.name === "UsernameExistsException") {
      const existing = await findNativeUserByEmail(userPoolId, email);
      if (existing) {
        await ensureNativeUserReadyForLinking(userPoolId, existing);
        return existing;
      }
    }
    throw err;
  }

  const username = createdUser.Username;

  await cognitoClient.send(
    new AdminSetUserPasswordCommand({
      UserPoolId: userPoolId,
      Username: username,
      Password: generateRandomPassword(),
      Permanent: true,
    })
  );

  await addUserToDefaultGroup(userPoolId, username);

  return createdUser;
}

async function addUserToDefaultGroup(userPoolId, username) {
  if (!DEFAULT_GROUP_NAME) {
    return;
  }
  try {
    await cognitoClient.send(
      new AdminAddUserToGroupCommand({
        UserPoolId: userPoolId,
        Username: username,
        GroupName: DEFAULT_GROUP_NAME,
      })
    );
  } catch (err) {
    if (err.name === "ResourceNotFoundException") {
      console.warn(`Cognito group '${DEFAULT_GROUP_NAME}' not found; skipping group assignment.`);
      return;
    }
    throw err;
  }
}

async function linkProviderToNativeUser(userPoolId, destinationUsername, providerName, providerUserId) {
  try {
    await cognitoClient.send(
      new AdminLinkProviderForUserCommand({
        UserPoolId: userPoolId,
        DestinationUser: {
          ProviderName: "Cognito",
          ProviderAttributeValue: destinationUsername,
        },
        SourceUser: {
          ProviderName: providerName,
          ProviderAttributeName: "Cognito_Subject",
          ProviderAttributeValue: providerUserId,
        },
      })
    );
  } catch (err) {
    if (err.name === "InvalidParameterException" && /already linked/i.test(err.message || "")) {
      console.info("External provider is already linked to destination user; continuing.", {
        destinationUsername,
        providerName,
      });
      return;
    }
    throw err;
  }
}

function generateRandomPassword() {
  const upper = "ABCDEFGHJKLMNPQRSTUVWXYZ";
  const lower = "abcdefghijkmnopqrstuvwxyz";
  const digits = "23456789";
  const special = "!@#$%^&*";
  const all = upper + lower + digits + special;

  const chars = [
    upper[crypto.randomInt(upper.length)],
    lower[crypto.randomInt(lower.length)],
    digits[crypto.randomInt(digits.length)],
    special[crypto.randomInt(special.length)],
  ];

  for (let i = chars.length; i < 24; i += 1) {
    chars.push(all[crypto.randomInt(all.length)]);
  }

  for (let i = chars.length - 1; i > 0; i -= 1) {
    const j = crypto.randomInt(i + 1);
    [chars[i], chars[j]] = [chars[j], chars[i]];
  }

  return chars.join("");
}
