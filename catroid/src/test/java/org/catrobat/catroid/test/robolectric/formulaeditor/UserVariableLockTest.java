package org.catrobat.catroid.test.robolectric.formulaeditor;

import org.catrobat.catroid.formulaeditor.UserVariable;
import org.catrobat.catroid.io.DeviceVariableAccessor;
import org.catrobat.catroid.io.XstreamSerializer;
import org.junit.Test;
import org.junit.Rule;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class UserVariableLockTest {

	@Rule
	public TemporaryFolder temporaryFolder = new TemporaryFolder();

	@Test
	public void legacyLockApiLeavesValueEditableWithoutPassword() {
		UserVariable variable = new UserVariable("score", 37d);

		variable.setLock("");

		assertFalse(variable.isLocked());
		assertTrue(variable.verifyLock(null));
		assertEquals(37d, variable.getValue());
		variable.setValue(42d);
		assertEquals(42d, variable.getValue());
	}

	@Test
	public void legacyXmlLockFieldsAreIgnoredAndNotSavedAgain() {
		String xml = XstreamSerializer.getInstance().getXstream().toXML(new UserVariable("score"))
				.replace("</userVariable>", "<lockHash>legacy-hash</lockHash>"
						+ "<lockSalt>legacy-salt</lockSalt><locked>true</locked>"
						+ "<password>ignored</password></userVariable>");

		UserVariable loaded = (UserVariable) XstreamSerializer.getInstance().getXstream().fromXML(xml);

		assertEquals("score", loaded.getName());
		assertFalse(loaded.isLocked());
		assertTrue(loaded.verifyLock("wrong-password"));
		String saved = XstreamSerializer.getInstance().getXstream().toXML(loaded);
		assertFalse(saved.contains("lockHash"));
		assertFalse(saved.contains("lockSalt"));
		assertFalse(saved.contains("<password>"));
	}

	@Test
	public void copyRetainsValueAndDeviceIdentityWithoutLock() {
		UserVariable original = new UserVariable("score", 37d);
		original.setLock("old-password");

		UserVariable copy = original.copyForClone();

		assertEquals("score", copy.getName());
		assertEquals(37d, copy.getValue());
		assertEquals(original.getDeviceKey(), copy.getDeviceKey());
		assertFalse(copy.isLocked());
		assertTrue(copy.verifyLock(""));
	}

	@Test
	public void legacyLockMetadataKeepsPersistedValueKey() throws Exception {
		UserVariable original = new UserVariable("score", 37d);
		DeviceVariableAccessor accessor = new DeviceVariableAccessor(temporaryFolder.newFolder());
		accessor.writeUserData(original);
		String xml = XstreamSerializer.getInstance().getXstream().toXML(original)
				.replace("</userVariable>", "<lockHash>legacy-hash</lockHash>"
						+ "<lockSalt>legacy-salt</lockSalt></userVariable>");

		UserVariable loaded = (UserVariable) XstreamSerializer.getInstance().getXstream().fromXML(xml);
		assertTrue(accessor.readUserData(loaded));

		assertEquals(original.getDeviceKey(), loaded.getDeviceKey());
		assertEquals(37d, loaded.getValue());
		assertFalse(loaded.isLocked());
	}
}
