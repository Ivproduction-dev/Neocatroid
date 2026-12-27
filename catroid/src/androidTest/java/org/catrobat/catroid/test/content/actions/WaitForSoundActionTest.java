/*
 * Catroid: An on-device visual programming system for Android devices
 * Copyright (C) 2010-2022 The Catrobat Team
 * (<http://developer.catrobat.org/credits>)
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * An additional term exception under section 7 of the GNU Affero
 * General Public License, version 3, is available at
 * http://developer.catrobat.org/license_additional_term
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package org.catrobat.catroid.test.content.actions;

import com.badlogic.gdx.scenes.scene2d.actions.SequenceAction;

import org.catrobat.catroid.ProjectManager;
import org.catrobat.catroid.audio.AudioService;
import org.catrobat.catroid.audio.AudioServiceHolder;
import org.catrobat.catroid.content.ActionFactory;
import org.catrobat.catroid.content.Project;
import org.catrobat.catroid.content.actions.WaitForSoundAction;
import org.catrobat.catroid.formulaeditor.Formula;
import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;

import androidx.test.core.app.ApplicationProvider;

import static junit.framework.TestCase.assertEquals;

import static org.junit.Assert.assertNotEquals;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@RunWith(JUnit4.class)
public class WaitForSoundActionTest {

	private static ProjectManager projectManager;
	private static Project project;
	private WaitForSoundAction action;
	private AudioService audioService;
	private AudioService previousAudioService;
	private String spriteName;
	private static final float SOUND_DURATION = 2.0f;
	private static final String PATH_TO_SOUND_FILE = "soundFilePath";

	@BeforeClass
	public static void setUpProjectManager() {
		project = new Project(ApplicationProvider.getApplicationContext(), "projectName");
		projectManager = ProjectManager.getInstance();
	}

	@Before
	public void setUp() {
		createProject(this.getClass().getSimpleName());
		previousAudioService = AudioServiceHolder.audioService;
		audioService = mock(AudioService.class);
		AudioServiceHolder.audioService = audioService;
		spriteName = project.getDefaultScene().getBackgroundSprite().getName();
	}

	@After
	public void tearDown() {
		AudioServiceHolder.audioService = previousAudioService;
	}

	@Test
	public void testWaitDurationSameAsSoundDuration() {
		createAction();
		action.act(0.1f);
		assertEquals(SOUND_DURATION, action.getDuration());
	}

	@Test
	public void testStopWaitWhenSoundStopsPlaying() {
		createAction();
		when(audioService.isSoundPlaying(eq(PATH_TO_SOUND_FILE), eq(spriteName))).thenReturn(true);
		action.act(0.1f);
		assertNotEquals(action.getTime(), action.getDuration(), 0.0);
		when(audioService.isSoundPlaying(eq(PATH_TO_SOUND_FILE), eq(spriteName))).thenReturn(false);
		action.act(0.1f);
		assertEquals(action.getTime(), action.getDuration());
	}

	@Test
	public void testWaitWhenDifferentSoundStartsPlaying() {
		createAction();
		when(audioService.isSoundPlaying(eq(PATH_TO_SOUND_FILE + "test"), eq(spriteName)))
				.thenReturn(true);
		action.act(0.1f);
		assertNotEquals(action.getTime(), action.getDuration(), 0.0);
	}

	@Test
	public void testWaitWhenOtherSpritePlayingSameSound() {
		createAction();
		when(audioService.isSoundPlaying(eq(PATH_TO_SOUND_FILE), eq("otherSprite")))
				.thenReturn(true);
		action.act(0.1f);
		assertNotEquals(action.getTime(), action.getDuration(), 0.0);
	}

	@Test
	public void testTimerFrozenWhileSoundPreparing() {
		createAction();
		when(audioService.isSoundPreparing(eq(PATH_TO_SOUND_FILE), eq(spriteName)))
				.thenReturn(true);
		action.act(0.5f);
		assertEquals(0.0f, action.getTime(), 0.0f);
		when(audioService.isSoundPreparing(eq(PATH_TO_SOUND_FILE), eq(spriteName)))
				.thenReturn(false);
		action.act(0.5f);
		assertEquals(0.5f, action.getTime(), 0.001f);
	}

	private void createProject(String projectName) {
		project = new Project(ApplicationProvider.getApplicationContext(), projectName);
		projectManager.setCurrentProject(project);
		projectManager.setCurrentSprite(project.getDefaultScene().getBackgroundSprite());
	}

	private void createAction() {
		action = (WaitForSoundAction) (new ActionFactory()).createWaitForSoundAction(
				project.getDefaultScene().getBackgroundSprite(), new SequenceAction(),
				new Formula(SOUND_DURATION),
				PATH_TO_SOUND_FILE);
	}
}
