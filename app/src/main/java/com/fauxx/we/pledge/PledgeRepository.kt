package com.fauxx.we.pledge

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** The app's one [PledgeBook], kept in the app's private files. */
@Singleton
class PledgeRepository @Inject constructor(
    @ApplicationContext context: Context,
) : PledgeBook(File(context.filesDir, "pledges"))
