package org.catrobat.catroid.test.robolectric.bricks;

import org.catrobat.catroid.ProjectManager;
import org.catrobat.catroid.content.Project;
import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.content.StartScript;
import org.catrobat.catroid.content.bricks.SetXBrick;
import org.catrobat.catroid.formulaeditor.Formula;
import org.catrobat.catroid.io.XstreamSerializer;
import org.catrobat.catroid.ui.recyclerview.fragment.ScriptFragment;
import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import static org.catrobat.catroid.common.Constants.UNDO_CODE_XML_FILE_NAME;
import static org.catrobat.catroid.content.bricks.Brick.BrickField.X_POSITION;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class ScriptUndoSnapshotTest {

	@Rule
	public TemporaryFolder temporaryFolder = new TemporaryFolder();

	@After
	public void tearDown() {
		ProjectManager.getInstance().resetProjectManager();
	}

	@Test
	public void snapshotContainsCurrentModelBeforeReturning() throws Exception {
		Project project = new Project(RuntimeEnvironment.getApplication(), "undo-test");
		project.setDirectory(temporaryFolder.newFolder());
		Sprite sprite = new Sprite("sprite");
		SetXBrick brick = new SetXBrick(1);
		StartScript script = new StartScript();
		script.addBrick(brick);
		sprite.addScript(script);
		project.getDefaultScene().addSprite(sprite);
		ProjectManager.getInstance().setCurrentProject(project);
		ProjectManager.getInstance().setCurrentSprite(sprite);
		ProjectManager.getInstance().setCurrentlyEditedScene(project.getDefaultScene());
		XstreamSerializer.getInstance().saveProject(project);
		brick.setFormulaWithBrickField(X_POSITION, new Formula(2));

		assertTrue(new ScriptFragment().copyProjectForUndoOption());

		File undoFile = new File(project.getDirectory(), UNDO_CODE_XML_FILE_NAME);
		String xml = new String(Files.readAllBytes(undoFile.toPath()), StandardCharsets.UTF_8);
		Project snapshot = (Project) XstreamSerializer.getInstance().getXstream().fromXML(xml);
		SetXBrick saved = (SetXBrick) snapshot.getDefaultScene().getSpriteList().get(1)
				.getScriptList().get(0).getBrickList().get(0);
		assertEquals(2d, saved.getFormulaWithBrickField(X_POSITION).interpretDouble(null), 0d);
	}

	@Test
	public void unchangedProjectStillCreatesSnapshot() throws Exception {
		Project project = new Project(RuntimeEnvironment.getApplication(), "unchanged-undo-test");
		project.setDirectory(temporaryFolder.newFolder());
		Sprite sprite = new Sprite("sprite");
		project.getDefaultScene().addSprite(sprite);
		ProjectManager.getInstance().setCurrentProject(project);
		ProjectManager.getInstance().setCurrentSprite(sprite);
		ProjectManager.getInstance().setCurrentlyEditedScene(project.getDefaultScene());
		XstreamSerializer serializer = XstreamSerializer.getInstance();
		assertTrue(serializer.saveProject(project));
		assertFalse(serializer.saveProject(project));

		assertTrue(new ScriptFragment().copyProjectForUndoOption());

		File undoFile = new File(project.getDirectory(), UNDO_CODE_XML_FILE_NAME);
		assertTrue(undoFile.isFile());
		assertEquals(new String(Files.readAllBytes(new File(project.getDirectory(), "code.xml").toPath()),
				StandardCharsets.UTF_8), new String(Files.readAllBytes(undoFile.toPath()), StandardCharsets.UTF_8));
	}

	@Test
	public void failedSaveDoesNotCreateSnapshotFromStaleCode() throws Exception {
		Project project = new Project(RuntimeEnvironment.getApplication(), "failed-undo-test");
		project.setDirectory(temporaryFolder.newFolder());
		Sprite sprite = new Sprite("sprite");
		project.getDefaultScene().addSprite(sprite);
		ProjectManager.getInstance().setCurrentProject(project);
		ProjectManager.getInstance().setCurrentSprite(sprite);
		ProjectManager.getInstance().setCurrentlyEditedScene(project.getDefaultScene());
		XstreamSerializer serializer = XstreamSerializer.getInstance();
		assertTrue(serializer.saveProject(project));
		ReflectionHelpers.setStaticField(XstreamSerializer.class, "instance", mock(XstreamSerializer.class));
		try {
			assertFalse(new ScriptFragment().copyProjectForUndoOption());
			assertFalse(new File(project.getDirectory(), UNDO_CODE_XML_FILE_NAME).exists());
		} finally {
			ReflectionHelpers.setStaticField(XstreamSerializer.class, "instance", serializer);
		}
	}
}
